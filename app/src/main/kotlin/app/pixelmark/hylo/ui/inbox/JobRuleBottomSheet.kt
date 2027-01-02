@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import java.time.ZoneId
import java.util.Locale

object JobRuleSheetTestTags {
    const val SHEET_ROOT: String = "job_rule_sheet_root"
    const val MODE_OPTION_PREFIX: String = "job_rule_mode_"
    const val TEMP_MUTE_4H: String = "job_rule_temp_mute_4h"
    const val TEMP_MUTE_8AM: String = "job_rule_temp_mute_8am"
    const val TEMP_MUTE_7D: String = "job_rule_temp_mute_7d"
    const val TEMP_MUTE_CLEAR: String = "job_rule_temp_mute_clear"
    const val ALWAYS_PUSH_FAILURES_SWITCH: String = "job_rule_always_push_failures"
    const val COLLAPSE_REPEATS_SWITCH: String = "job_rule_collapse_repeats"
    const val EXCLUDE_NOISE_SWITCH: String = "job_rule_exclude_noise"
    const val SAVE_BUTTON: String = "job_rule_save_button"
}

private data class JobModeOption(
    val id: String,
    val title: String,
    val description: String,
)

private val CanonicalJobModes: List<JobModeOption> = listOf(
    JobModeOption(
        id = InboxJobRuleEntity.MODE_IMMEDIATE,
        title = "Immediate",
        description = "Push and mark unread as soon as each run finishes.",
    ),
    JobModeOption(
        id = InboxJobRuleEntity.MODE_DIGEST,
        title = "Digest",
        description = "Hold routine OK outputs for the next scheduled digest slot.",
    ),
    JobModeOption(
        id = InboxJobRuleEntity.MODE_FAILURES,
        title = "Failures only",
        description = "Stay quiet on OK runs; push immediately on errors or attention.",
    ),
    JobModeOption(
        id = InboxJobRuleEntity.MODE_INBOX_ONLY,
        title = "Inbox only",
        description = "Keep unread in Inbox with zero phone push notifications.",
    ),
    JobModeOption(
        id = InboxJobRuleEntity.MODE_QUIET,
        title = "Mute",
        description = "Log silently to Activity with no badge and no push.",
    ),
)

private enum class JobClassOverrideChoice(val label: String, val wireValue: String?) {
    AUTO("Auto", null),
    EXPLICIT("Explicit", "explicit"),
    SILENT("Silent", "silent"),
}

/**
 * M3 Expressive bottom sheet for editing per-job notification rules, temporary job mute windows,
 * auto-classification overrides, and alert hygiene toggles.
 */
@Composable
fun JobRuleBottomSheet(
    rule: InboxJobRuleEntity,
    onDismiss: () -> Unit,
    onSave: (InboxJobRuleUpdateRequest) -> Unit,
    modifier: Modifier = Modifier,
    onQuickMuteSeconds: ((Double?) -> Unit)? = null,
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
    ) {
        JobRuleSheetContent(
            rule = rule,
            onDismiss = onDismiss,
            onSave = onSave,
            onQuickMuteSeconds = onQuickMuteSeconds,
            nowEpochSec = nowEpochSec,
            zoneId = zoneId,
        )
    }
}

@Composable
internal fun JobRuleSheetContent(
    rule: InboxJobRuleEntity,
    onDismiss: () -> Unit,
    onSave: (InboxJobRuleUpdateRequest) -> Unit,
    modifier: Modifier = Modifier,
    onQuickMuteSeconds: ((Double?) -> Unit)? = null,
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme

    var selectedMode by remember(rule.machineId, rule.profileName, rule.jobId, rule.mode) {
        mutableStateOf(
            CanonicalJobModes.firstOrNull { it.id == rule.mode }?.id
                ?: InboxJobRuleEntity.MODE_FAILURES,
        )
    }
    var selectedClassOverride by remember(rule.machineId, rule.profileName, rule.jobId, rule.classOverride) {
        mutableStateOf(
            when (rule.classOverride?.trim()?.lowercase(Locale.US)) {
                "explicit" -> JobClassOverrideChoice.EXPLICIT
                "silent" -> JobClassOverrideChoice.SILENT
                else -> JobClassOverrideChoice.AUTO
            },
        )
    }
    var alwaysPushFailures by remember(rule.machineId, rule.profileName, rule.jobId, rule.alwaysPushFailures) {
        mutableStateOf(rule.alwaysPushFailures)
    }
    var collapseRepeats by remember(rule.machineId, rule.profileName, rule.jobId, rule.collapseRepeatAlerts) {
        mutableStateOf(rule.collapseRepeatAlerts)
    }
    var excludeNoise by remember(rule.machineId, rule.profileName, rule.jobId, rule.excludeNoise) {
        mutableStateOf(rule.excludeNoise)
    }

    val mutedUntilEpochSec = rule.mutedUntilEpochSec
    val isMuted = mutedUntilEpochSec != null && mutedUntilEpochSec > nowEpochSec

    fun triggerTempMute(seconds: Double?) {
        if (onQuickMuteSeconds != null) {
            onQuickMuteSeconds(seconds)
        } else if (seconds == null) {
            onSave(InboxJobRuleUpdateRequest(clearMute = true))
        } else {
            onSave(InboxJobRuleUpdateRequest(muteForSeconds = seconds))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .testTag(JobRuleSheetTestTags.SHEET_ROOT)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header: Job title, @profile, schedule, external delivery target badge
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = rule.jobName,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append("@").append(rule.profileName)
                    if (rule.scheduleDisplay.isNotBlank()) {
                        append(" · ").append(rule.scheduleDisplay)
                    }
                },
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (rule.deliverDisplay.isNotBlank()) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = rule.deliverDisplay,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Surface(
                    shape = HyloShapeTokens.Full,
                    color = scheme.surfaceContainerHighest,
                    contentColor = scheme.onSurfaceVariant,
                ) {
                    val provenance = buildString {
                        append("class: ").append(rule.inferredClass)
                        if (rule.classReason.isNotBlank()) {
                            append(" · ").append(rule.classReason.replace('_', ' '))
                        }
                        if (rule.classConfidence.isNotBlank()) {
                            append(" (").append(rule.classConfidence).append(")")
                        }
                    }
                    Text(
                        text = provenance,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Text(
                text = stringResource(R.string.inbox_job_rule_scope_note),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        // Optional Class Override (Auto / Explicit / Silent)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.inbox_job_rule_class_override_title),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = scheme.onSurface,
            )
            HyloConnectedButtonGroup(
                items = JobClassOverrideChoice.entries,
                selectedItem = selectedClassOverride,
                onSelect = { selectedClassOverride = it },
                labelProvider = { it.label },
            )
        }

        // Mode selector
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.inbox_job_rule_mode_title),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = scheme.onSurface,
            )
            HyloSegmentedCardGroup {
                CanonicalJobModes.forEach { option ->
                    val selected = selectedMode == option.id
                    HyloSegmentedCardItem(
                        containerColor = if (selected) {
                            scheme.primaryContainer
                        } else {
                            scheme.surfaceContainer
                        },
                        contentColor = if (selected) {
                            scheme.onPrimaryContainer
                        } else {
                            scheme.onSurface
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        selectedMode = option.id
                                    },
                                )
                                .testTag("${JobRuleSheetTestTags.MODE_OPTION_PREFIX}${option.id}")
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) {
                                        scheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        scheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Temporary Mute Job row
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.inbox_job_rule_temp_mute_title),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = scheme.onSurface,
                )
                if (isMuted && rule.mutedUntilEpochSec != null) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = scheme.tertiaryContainer,
                        contentColor = scheme.onTertiaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsOff,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.inbox_job_rule_muted_until,
                                    formatEpochShort(mutedUntilEpochSec, nowEpochSec, zoneId),
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            )
                        }
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        triggerTempMute(14400.0)
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(JobRuleSheetTestTags.TEMP_MUTE_4H),
                ) {
                    Text(stringResource(R.string.inbox_mute_4h), style = MaterialTheme.typography.labelLargeEmphasized)
                }
                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        triggerTempMute(secondsUntilNext8Am(nowEpochSec, zoneId))
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(JobRuleSheetTestTags.TEMP_MUTE_8AM),
                ) {
                    Text(stringResource(R.string.inbox_mute_until_8am), style = MaterialTheme.typography.labelLargeEmphasized)
                }
                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        triggerTempMute(7.0 * 86400.0)
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(JobRuleSheetTestTags.TEMP_MUTE_7D),
                ) {
                    Text(stringResource(R.string.inbox_mute_7d), style = MaterialTheme.typography.labelLargeEmphasized)
                }
                if (isMuted) {
                    TextButton(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            triggerTempMute(null)
                        },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(JobRuleSheetTestTags.TEMP_MUTE_CLEAR),
                    ) {
                        Text(stringResource(R.string.inbox_action_unmute), style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
            }
        }

        // Granular alert hygiene toggles
        HyloSegmentedCardGroup {
            HyloSegmentedCardItem {
                JobRuleToggleRow(
                    title = stringResource(R.string.inbox_job_rule_always_push_title),
                    subtitle = stringResource(R.string.inbox_job_rule_always_push_subtitle),
                    checked = alwaysPushFailures,
                    onCheckedChange = { alwaysPushFailures = it },
                    testTag = JobRuleSheetTestTags.ALWAYS_PUSH_FAILURES_SWITCH,
                )
            }
            HyloSegmentedCardItem {
                JobRuleToggleRow(
                    title = stringResource(R.string.inbox_job_rule_collapse_title),
                    subtitle = stringResource(R.string.inbox_job_rule_collapse_subtitle),
                    checked = collapseRepeats,
                    onCheckedChange = { collapseRepeats = it },
                    testTag = JobRuleSheetTestTags.COLLAPSE_REPEATS_SWITCH,
                )
            }
            HyloSegmentedCardItem {
                JobRuleToggleRow(
                    title = stringResource(R.string.inbox_job_rule_exclude_noise_title),
                    subtitle = stringResource(R.string.inbox_job_rule_exclude_noise_subtitle),
                    checked = excludeNoise,
                    onCheckedChange = { excludeNoise = it },
                    testTag = JobRuleSheetTestTags.EXCLUDE_NOISE_SWITCH,
                )
            }
        }

        HorizontalDivider(color = scheme.outlineVariant)

        // Cancel / Save action buttons (>= 48.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
            ) {
                Text(stringResource(R.string.inbox_action_cancel), style = MaterialTheme.typography.labelLargeEmphasized)
            }
            Button(
                onClick = {
                    haptics(HyloHapticEvent.CONFIRM)
                    val clearOverride =
                        selectedClassOverride == JobClassOverrideChoice.AUTO && rule.classOverride != null
                    onSave(
                        InboxJobRuleUpdateRequest(
                            classOverride = selectedClassOverride.wireValue,
                            clearClassOverride = clearOverride,
                            mode = selectedMode,
                            alwaysPushFailures = alwaysPushFailures,
                            collapseRepeatAlerts = collapseRepeats,
                            excludeNoise = excludeNoise,
                        ),
                    )
                },
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(JobRuleSheetTestTags.SAVE_BUTTON),
            ) {
                Text(stringResource(R.string.inbox_action_save), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun JobRuleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = { next ->
                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                    onCheckedChange(next)
                },
            )
            .testTag(testTag)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = scheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

internal fun buildDefaultInboxJobRuleDraft(
    machineId: String,
    job: CronJobItem,
): InboxJobRuleEntity = InboxJobRuleEntity(
    machineId = machineId,
    profileName = job.effectiveProfile,
    jobId = job.id,
    jobName = job.displayTitle,
    scheduleDisplay = job.scheduleDisplay,
    deliverDisplay = job.deliverDisplay,
    mode = InboxJobRuleEntity.MODE_FAILURES,
    alwaysPushFailures = true,
    collapseRepeatAlerts = true,
    excludeNoise = true,
)

internal fun InboxHubBindings.resolveOrDraftJobRule(job: CronJobItem): InboxJobRuleEntity =
    findJobRule(job.effectiveProfile, job.id)
        ?: buildDefaultInboxJobRuleDraft(
            machineId = server?.machineId.orEmpty(),
            job = job,
        )

internal fun isInboxJobRuleTemporarilyMuted(
    rule: InboxJobRuleEntity?,
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
): Boolean {
    val mutedUntil = rule?.mutedUntilEpochSec
    return mutedUntil != null && mutedUntil > nowEpochSec
}

internal fun isInboxJobRuleAlertActive(
    rule: InboxJobRuleEntity?,
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
): Boolean {
    if (isInboxJobRuleTemporarilyMuted(rule, nowEpochSec)) return false
    return (rule?.mode ?: InboxJobRuleEntity.MODE_FAILURES) != InboxJobRuleEntity.MODE_QUIET
}

internal fun formatInboxJobRuleBadgeLabel(
    rule: InboxJobRuleEntity?,
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
): String {
    if (isInboxJobRuleTemporarilyMuted(rule, nowEpochSec)) return "Muted"
    return when (rule?.mode ?: InboxJobRuleEntity.MODE_FAILURES) {
        InboxJobRuleEntity.MODE_IMMEDIATE -> "Immediate"
        InboxJobRuleEntity.MODE_DIGEST -> "Digest"
        InboxJobRuleEntity.MODE_INBOX_ONLY -> "Inbox only"
        InboxJobRuleEntity.MODE_QUIET -> "Muted"
        else -> "Failures"
    }
}

@Composable
internal fun inboxJobRuleBadgeStyle(
    rule: InboxJobRuleEntity?,
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
): Triple<Color, Color, ImageVector> {
    val cs = MaterialTheme.colorScheme
    if (isInboxJobRuleTemporarilyMuted(rule, nowEpochSec)) {
        return Triple(
            cs.surfaceContainerHighest,
            cs.onSurfaceVariant,
            Icons.Rounded.NotificationsOff,
        )
    }
    return when (rule?.mode ?: InboxJobRuleEntity.MODE_FAILURES) {
        InboxJobRuleEntity.MODE_IMMEDIATE -> Triple(
            cs.primaryContainer,
            cs.onPrimaryContainer,
            Icons.Rounded.NotificationsActive,
        )
        InboxJobRuleEntity.MODE_DIGEST -> Triple(
            cs.secondaryContainer,
            cs.onSecondaryContainer,
            Icons.Rounded.Notifications,
        )
        InboxJobRuleEntity.MODE_INBOX_ONLY -> Triple(
            cs.secondaryContainer,
            cs.onSecondaryContainer,
            Icons.Rounded.Inbox,
        )
        InboxJobRuleEntity.MODE_QUIET -> Triple(
            cs.surfaceContainerHighest,
            cs.onSurfaceVariant,
            Icons.Rounded.NotificationsOff,
        )
        else -> Triple(
            cs.tertiaryContainer,
            cs.onTertiaryContainer,
            Icons.Rounded.ErrorOutline,
        )
    }
}

