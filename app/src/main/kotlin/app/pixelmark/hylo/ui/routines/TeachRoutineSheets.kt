@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.BrowserSessionDescriptor
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure

@Composable
internal fun TeachRoutineLauncherSheet(
    profiles: List<AgentProfileEntity>,
    activeProfileName: String,
    activeBrowserSessions: List<BrowserSessionDescriptor>,
    isLoadingSessions: Boolean,
    unavailableReason: String?,
    isBusy: Boolean,
    onRefreshSessions: () -> Unit,
    onStartNewSession: (profileName: String, startUrl: String, goalHint: String) -> Unit,
    onAttachSession: (session: BrowserSessionDescriptor, goalHint: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    var selectedProfile by rememberSaveable(activeProfileName) { mutableStateOf(activeProfileName) }
    var startUrl by rememberSaveable { mutableStateOf("") }
    var goalHint by rememberSaveable { mutableStateOf("") }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag(RoutinesTestTags.TEACH_LAUNCHER_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FiberManualRecord,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Teach Routine",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                    Text(
                        text = "Demonstrate a browser workflow once. Passwords, OTP codes, and secrets are scrubbed before drafting SKILL.md.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!unavailableReason.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = unavailableReason,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (profiles.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Teammate profile",
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        profiles.forEach { profile ->
                            FilterChip(
                                selected = selectedProfile.equals(profile.profileName, ignoreCase = true),
                                onClick = { selectedProfile = profile.profileName },
                                shape = HyloShapeTokens.Full,
                                label = { Text("@${profile.profileName}") },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = startUrl,
                onValueChange = { startUrl = it },
                label = { Text("Starting URL (optional)") },
                placeholder = { Text("https://app.example.com/reports") },
                leadingIcon = {
                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                singleLine = true,
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.TEACH_START_URL_INPUT),
            )

            OutlinedTextField(
                value = goalHint,
                onValueChange = { goalHint = it },
                label = { Text("What should this routine accomplish?") },
                placeholder = { Text("Export weekly invoices CSV and check totals") },
                minLines = 2,
                maxLines = 4,
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.TEACH_GOAL_INPUT),
            )

            Button(
                onClick = {
                    haptics(HyloHapticEvent.TAP)
                    onStartNewSession(selectedProfile, startUrl, goalHint)
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesTestTags.TEACH_START_SESSION_BUTTON),
            ) {
                if (isBusy) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        contentDescription = "Starting browser session",
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Launching browser...", style = MaterialTheme.typography.labelLargeEmphasized)
                } else {
                    Icon(Icons.Rounded.FiberManualRecord, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Start Recording in Browser", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Or attach to an active browser (${activeBrowserSessions.size})",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
                TextButton(
                    onClick = onRefreshSessions,
                    enabled = !isLoadingSessions && !isBusy,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Refresh")
                }
            }

            if (isLoadingSessions) {
                Row(
                    modifier = Modifier.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(18.dp),
                        contentDescription = "Loading browser sessions",
                    )
                    Text(
                        text = "Checking running browser sessions...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (activeBrowserSessions.isEmpty()) {
                Text(
                    text = "No running browser sessions right now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    activeBrowserSessions.forEach { session ->
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = session.title.ifBlank { session.url.ifBlank { session.sessionId } },
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "@${session.profile} · ${session.url.ifBlank { session.sessionId }}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        onAttachSession(session, goalHint)
                                    },
                                    enabled = !isBusy,
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag("${RoutinesTestTags.TEACH_ATTACH_SESSION_PREFIX}${session.sessionId}"),
                                ) {
                                    Text("Record")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
internal fun DraftSkillReviewSheet(
    draft: DraftSkillReviewState,
    deliveryTargets: List<String>,
    isBusy: Boolean,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSaveSkill: (
        skillName: String,
        skillCategory: String,
        skillMarkdown: String,
        alsoCreateRoutine: Boolean,
        routineName: String,
        routineSchedule: String,
        routinePrompt: String,
        routineDeliver: String,
    ) -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val hostView = LocalView.current
    EnforceWindowFlagSecure((hostView.context as? android.app.Activity)?.window)

    var skillName by rememberSaveable(draft.recordingId) { mutableStateOf(draft.skillName) }
    var skillCategory by rememberSaveable(draft.recordingId) { mutableStateOf(draft.skillCategory) }
    var skillMarkdown by rememberSaveable(draft.recordingId) { mutableStateOf(draft.skillMarkdown) }
    var stepsExpanded by rememberSaveable(draft.recordingId) { mutableStateOf(draft.steps.isNotEmpty()) }
    var scheduleExpanded by rememberSaveable(draft.recordingId) { mutableStateOf(false) }
    var routineName by rememberSaveable(draft.recordingId) { mutableStateOf(draft.suggestedRoutineName) }
    var routineSchedule by rememberSaveable(draft.recordingId) { mutableStateOf(draft.suggestedSchedule) }
    var routinePrompt by rememberSaveable(draft.recordingId) { mutableStateOf(draft.suggestedPrompt) }
    var routineDeliver by rememberSaveable(draft.recordingId) {
        mutableStateOf(deliveryTargets.firstOrNull { it.equals("local", ignoreCase = true) } ?: "local")
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag(RoutinesTestTags.DRAFT_SKILL_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Review Draft Skill",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                text = "Target profile: @${draft.profileName} · Nothing is installed until you explicitly save.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (draft.warnings.isNotEmpty()) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            draft.warnings.forEach { warning ->
                                Text(text = warning, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            val redactedStepsCount = draft.steps.count { it.redacted }
            if (draft.placeholders.isNotEmpty() || redactedStepsCount > 0) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(RoutinesTestTags.DRAFT_SKILL_REDACTION_BANNER),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Secrets & PII scrubbed before synthesis",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }
                        Text(
                            text = "Sensitive inputs were replaced with vault or prompt placeholders so credentials never enter SKILL.md.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (draft.placeholders.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                draft.placeholders.forEach { token ->
                                    Surface(
                                        shape = HyloShapeTokens.ExtraSmall,
                                        color = MaterialTheme.colorScheme.surface,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                    ) {
                                        Text(
                                            text = token,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (draft.steps.isNotEmpty()) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Captured semantic steps (${draft.steps.size})",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                            TextButton(
                                onClick = { stepsExpanded = !stepsExpanded },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag(RoutinesTestTags.DRAFT_SKILL_STEPS_TOGGLE),
                            ) {
                                Text(if (stepsExpanded) "Hide" else "Show")
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (stepsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                )
                            }
                        }
                        if (stepsExpanded) {
                            draft.steps.forEachIndexed { idx, step ->
                                val num = step.stepIndex.takeIf { it > 0 } ?: (idx + 1)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "$num.",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${step.action} · ${step.semanticTargetSummary()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (step.redacted && !step.redactedPlaceholder.isNullOrBlank()) {
                                            Text(
                                                text = "Redacted -> ${step.redactedPlaceholder}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = skillName,
                onValueChange = { skillName = it },
                label = { Text("Skill name") },
                singleLine = true,
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.DRAFT_SKILL_NAME_INPUT),
            )

            OutlinedTextField(
                value = skillCategory,
                onValueChange = { skillCategory = it },
                label = { Text("Category") },
                singleLine = true,
                shape = HyloShapeTokens.Small,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = skillMarkdown,
                onValueChange = { skillMarkdown = it },
                label = { Text("SKILL.md Markdown (review & edit)") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                minLines = 7,
                maxLines = 14,
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.DRAFT_SKILL_MARKDOWN_INPUT),
            )

            Surface(
                shape = HyloShapeTokens.Medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Schedule as recurring routine",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }
                        TextButton(
                            onClick = { scheduleExpanded = !scheduleExpanded },
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(RoutinesTestTags.DRAFT_SKILL_ROUTINE_SECTION_TOGGLE),
                        ) {
                            Text(if (scheduleExpanded) "Hide" else "Configure")
                        }
                    }

                    if (scheduleExpanded) {
                        OutlinedTextField(
                            value = routineName,
                            onValueChange = { routineName = it },
                            label = { Text("Routine name") },
                            singleLine = true,
                            shape = HyloShapeTokens.Small,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = routineSchedule,
                            onValueChange = { routineSchedule = it },
                            label = { Text("Schedule") },
                            supportingText = { Text("Cron expression or interval like 'every 1 day'") },
                            singleLine = true,
                            shape = HyloShapeTokens.Small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(RoutinesTestTags.DRAFT_SKILL_SCHEDULE_INPUT),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                "Every 30m" to "every 30m",
                                "Every 2h" to "every 2h",
                                "Daily 9 AM" to "0 9 * * *",
                                "Weekdays 9 AM" to "0 9 * * 1-5",
                            ).forEach { (presetLabel, presetExpr) ->
                                FilterChip(
                                    selected = routineSchedule.trim() == presetExpr,
                                    onClick = { routineSchedule = presetExpr },
                                    shape = HyloShapeTokens.Full,
                                    label = { Text(presetLabel) },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = routinePrompt,
                            onValueChange = { routinePrompt = it },
                            label = { Text("Routine prompt") },
                            minLines = 2,
                            maxLines = 4,
                            shape = HyloShapeTokens.Small,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val cleanTargets = (deliveryTargets + "local" + "inbox").distinct()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            cleanTargets.forEach { target ->
                                FilterChip(
                                    selected = routineDeliver.equals(target, ignoreCase = true),
                                    onClick = { routineDeliver = target },
                                    shape = HyloShapeTokens.Full,
                                    label = { Text(target) },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Discard")
                }
                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.TAP)
                        onSaveSkill(
                            skillName,
                            skillCategory,
                            skillMarkdown,
                            false,
                            routineName,
                            routineSchedule,
                            routinePrompt,
                            routineDeliver,
                        )
                    },
                    enabled = !isBusy && skillName.trim().isNotEmpty() && skillMarkdown.trim().isNotEmpty(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(RoutinesTestTags.DRAFT_SKILL_SAVE_BUTTON),
                ) {
                    Text("Save Skill")
                }
            }

            Button(
                onClick = {
                    haptics(HyloHapticEvent.TAP)
                    onSaveSkill(
                        skillName,
                        skillCategory,
                        skillMarkdown,
                        true,
                        routineName,
                        routineSchedule,
                        routinePrompt,
                        routineDeliver,
                    )
                },
                enabled = !isBusy &&
                    skillName.trim().isNotEmpty() &&
                    skillMarkdown.trim().isNotEmpty() &&
                    routineSchedule.trim().isNotEmpty(),
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesTestTags.DRAFT_SKILL_SAVE_AND_SCHEDULE_BUTTON),
            ) {
                if (isBusy) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        contentDescription = "Saving drafted skill",
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...", style = MaterialTheme.typography.labelLargeEmphasized)
                } else {
                    Text("Save & Schedule Routine", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
