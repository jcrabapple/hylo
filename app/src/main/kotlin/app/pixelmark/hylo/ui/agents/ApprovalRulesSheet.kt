@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.agents

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.ApprovalRuleSimulateResponse

private enum class RuleEffectCategory(
    val wireEffect: String,
    val title: String,
) {
    DENY(ApprovalRuleItem.EFFECT_DENY, "Deny"),
    ASK_FIRST(ApprovalRuleItem.EFFECT_ASK_FIRST, "Ask First"),
    ALWAYS_ALLOW(ApprovalRuleItem.EFFECT_ALWAYS_ALLOW, "Always Allow"),
}

@Composable
internal fun ApprovalRulesSheet(
    state: GuardrailsEditorState,
    onRefresh: () -> Unit,
    onToggleRule: (ApprovalRuleItem) -> Unit,
    onDeleteRule: (ApprovalRuleItem) -> Unit,
    onCompileInputChanged: (String) -> Unit,
    onCompileRules: () -> Unit,
    onSaveCompiledRule: (Int) -> Unit,
    onDismissCompiledRule: (Int) -> Unit,
    onSimulateRule: (kind: String, target: String, access: String?, context: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    var simulateExpanded by rememberSaveable(state.profileName) { mutableStateOf(false) }
    var simKind by rememberSaveable(state.profileName) { mutableStateOf(ApprovalRuleItem.KIND_COMMAND) }
    var simContext by rememberSaveable(state.profileName) { mutableStateOf(ApprovalRuleItem.CONTEXT_INTERACTIVE) }
    var simAccess by rememberSaveable(state.profileName) { mutableStateOf("read") }
    var simTarget by rememberSaveable(state.profileName) { mutableStateOf("") }
    var pendingDenyDeleteId by rememberSaveable(state.profileName) { mutableStateOf<String?>(null) }
    val pendingDenyDeleteRule = pendingDenyDeleteId?.let { id ->
        state.rules.firstOrNull { it.id == id }
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag(AgentsStudioTestTags.GUARDRAILS_SHEET),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Guardrails · ${state.displayName}",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "@${state.profileName} · deterministic approval policy",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !state.isLoading,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh guardrails",
                    )
                }
            }

            // Tier 0 Protected Floor — always visible and non-editable
            Tier0ProtectedFloorCard(items = state.tier0Summary)

            if (!state.unavailableReason.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AgentsStudioTestTags.GUARDRAILS_UNAVAILABLE_BANNER),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Unavailable on this host",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                            )
                            Text(
                                text = state.unavailableReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (state.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(contentDescription = "Loading guardrails")
                }
            } else if (state.unavailableReason == null) {
                // Categorized Standing Rules (Deny -> Ask First -> Always Allow)
                if (state.rules.isEmpty()) {
                    Surface(
                        shape = HyloShapeTokens.Medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No standing rules saved for @${state.profileName} yet. Interactive confirmations and plain-English rules appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else {
                    for (category in RuleEffectCategory.entries) {
                        val groupRules = state.rules.filter {
                            it.normalizedEffect == category.wireEffect
                        }
                        if (groupRules.isNotEmpty()) {
                            RuleCategorySection(
                                category = category,
                                rules = groupRules,
                                isMutating = state.isMutating,
                                onToggleRule = { rule ->
                                    haptics(HyloHapticEvent.TICK)
                                    onToggleRule(rule)
                                },
                                onDeleteRule = { rule ->
                                    haptics(HyloHapticEvent.REJECT)
                                    if (rule.normalizedEffect == ApprovalRuleItem.EFFECT_DENY) {
                                        pendingDenyDeleteId = rule.id
                                    } else {
                                        onDeleteRule(rule)
                                    }
                                },
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Plain-English rule compiler -> explicit confirmation card (never auto-saved)
                PlainEnglishCompilerSection(
                    state = state,
                    onCompileInputChanged = onCompileInputChanged,
                    onCompileRules = {
                        haptics(HyloHapticEvent.TAP)
                        onCompileRules()
                    },
                    onSaveCompiledRule = { idx ->
                        haptics(HyloHapticEvent.CONFIRM)
                        onSaveCompiledRule(idx)
                    },
                    onDismissCompiledRule = onDismissCompiledRule,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Collapsible rule evaluation simulator
                RuleSimulateSection(
                    expanded = simulateExpanded,
                    onToggleExpanded = { simulateExpanded = !simulateExpanded },
                    simKind = simKind,
                    onSelectKind = { simKind = it },
                    simContext = simContext,
                    onSelectContext = { simContext = it },
                    simAccess = simAccess,
                    onSelectAccess = { simAccess = it },
                    simTarget = simTarget,
                    onTargetChanged = { simTarget = it },
                    isSimulating = state.isSimulating,
                    simulationResult = state.simulationResult,
                    onSimulate = {
                        haptics(HyloHapticEvent.TAP)
                        onSimulateRule(
                            simKind,
                            simTarget,
                            if (simKind == ApprovalRuleItem.KIND_ACCESS) simAccess else null,
                            simContext,
                        )
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Close", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }

    val denyRule = pendingDenyDeleteRule
    if (denyRule != null) {
        val denyTitle = denyRule.label.trim().ifBlank { denyRule.scopeSummary() }
        AlertDialog(
            onDismissRequest = { pendingDenyDeleteId = null },
            title = {
                Text(
                    text = "Delete Deny guardrail?",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = "Permanently delete \"$denyTitle\"? Deny rules block actions before they run, so removing one weakens protection for @${state.profileName}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        pendingDenyDeleteId = null
                        onDeleteRule(denyRule)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Delete rule")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDenyDeleteId = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun Tier0ProtectedFloorCard(items: List<String>) {
    Surface(
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(AgentsStudioTestTags.GUARDRAILS_TIER0_CARD),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Protected Floor (Tier 0)",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = HyloShapeTokens.ExtraSmall,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = "Non-editable",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = "Hardcoded host safeguards cannot be overridden by standing rules, prompts, or skills.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (line in items) {
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun RuleCategorySection(
    category: RuleEffectCategory,
    rules: List<ApprovalRuleItem>,
    isMutating: Boolean,
    onToggleRule: (ApprovalRuleItem) -> Unit,
    onDeleteRule: (ApprovalRuleItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = HyloShapeTokens.ExtraSmall,
                color = when (category) {
                    RuleEffectCategory.DENY -> MaterialTheme.colorScheme.errorContainer
                    RuleEffectCategory.ASK_FIRST -> MaterialTheme.colorScheme.secondaryContainer
                    RuleEffectCategory.ALWAYS_ALLOW -> MaterialTheme.colorScheme.primaryContainer
                },
            ) {
                Text(
                    text = "${rules.size}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        for (rule in rules) {
            StandingRuleCard(
                rule = rule,
                isMutating = isMutating,
                onToggle = { onToggleRule(rule) },
                onDelete = { onDeleteRule(rule) },
            )
        }
    }
}

@Composable
private fun StandingRuleCard(
    rule: ApprovalRuleItem,
    isMutating: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val displayTitle = rule.label.trim().ifBlank { rule.scopeSummary() }
    val effectBg = when (rule.normalizedEffect) {
        ApprovalRuleItem.EFFECT_DENY -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
        ApprovalRuleItem.EFFECT_ALWAYS_ALLOW -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.68f)
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val effectFg = when (rule.normalizedEffect) {
        ApprovalRuleItem.EFFECT_DENY -> MaterialTheme.colorScheme.onErrorContainer
        ApprovalRuleItem.EFFECT_ALWAYS_ALLOW -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${AgentsStudioTestTags.GUARDRAILS_RULE_ROW_PREFIX}${rule.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = rule.scopeSummary(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = effectBg,
                        contentColor = effectFg,
                    ) {
                        Text(
                            text = rule.effectDisplayLabel(),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Text(
                            text = rule.contextDisplayLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (!rule.expiresAt.isNullOrBlank()) {
                        Surface(
                            shape = HyloShapeTokens.ExtraSmall,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Text(
                                text = "Expires ${rule.expiresAt}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            Switch(
                checked = rule.enabled,
                onCheckedChange = { onToggle() },
                enabled = !isMutating,
                modifier = Modifier
                    .semantics {
                        contentDescription = "Enable or disable $displayTitle"
                    }
                    .testTag("${AgentsStudioTestTags.GUARDRAILS_RULE_TOGGLE_PREFIX}${rule.id}"),
            )

            IconButton(
                onClick = onDelete,
                enabled = !isMutating,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag("${AgentsStudioTestTags.GUARDRAILS_RULE_DELETE_PREFIX}${rule.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete rule $displayTitle",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun PlainEnglishCompilerSection(
    state: GuardrailsEditorState,
    onCompileInputChanged: (String) -> Unit,
    onCompileRules: () -> Unit,
    onSaveCompiledRule: (Int) -> Unit,
    onDismissCompiledRule: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Add rule in plain English",
            style = MaterialTheme.typography.titleSmallEmphasized,
        )
        Text(
            text = "Describe a guardrail below. Hylo previews the structured rule before saving — nothing is enabled until you tap Save Rule.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.compileInput,
            onValueChange = onCompileInputChanged,
            label = { Text("Rule description") },
            placeholder = { Text("e.g. Always allow reading ~/notes and calling api.github.com") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(AgentsStudioTestTags.GUARDRAILS_COMPILE_INPUT),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Button(
                onClick = onCompileRules,
                enabled = !state.isCompiling && state.compileInput.isNotBlank(),
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(AgentsStudioTestTags.GUARDRAILS_COMPILE_BUTTON),
            ) {
                Text(
                    text = if (state.isCompiling) "Compiling..." else "Preview Rule",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }

        val hasPreviewContent = state.compiledProposals.isNotEmpty() ||
            state.compileWarnings.isNotEmpty() ||
            state.compileRejectedTier0.isNotEmpty()
        if (hasPreviewContent) {
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AgentsStudioTestTags.GUARDRAILS_COMPILED_PREVIEW),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Compiled rule preview",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )

                    if (state.compileRejectedTier0.isNotEmpty()) {
                        Surface(
                            shape = HyloShapeTokens.Small,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Blocked by Tier 0 Protected Floor",
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                    )
                                }
                                for (rejected in state.compileRejectedTier0) {
                                    Text(
                                        text = "• $rejected",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }

                    if (state.compileWarnings.isNotEmpty()) {
                        Surface(
                            shape = HyloShapeTokens.Small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                for (warning in state.compileWarnings) {
                                    Text(
                                        text = "Note: $warning",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }

                    state.compiledProposals.forEachIndexed { idx, proposal ->
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = HyloShapeTokens.ExtraSmall,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ) {
                                        Text(
                                            text = proposal.effectDisplayLabel(),
                                            style = MaterialTheme.typography.labelSmallEmphasized,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                    Surface(
                                        shape = HyloShapeTokens.ExtraSmall,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        Text(
                                            text = proposal.contextDisplayLabel(),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (proposal.label.isNotBlank()) {
                                    Text(
                                        text = proposal.label,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                    )
                                }
                                Text(
                                    text = proposal.scopeSummary(),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                ) {
                                    TextButton(
                                        onClick = { onDismissCompiledRule(idx) },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag("${AgentsStudioTestTags.GUARDRAILS_DISMISS_COMPILED_PREFIX}$idx"),
                                    ) {
                                        Text("Discard")
                                    }
                                    Button(
                                        onClick = { onSaveCompiledRule(idx) },
                                        enabled = !state.isMutating,
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag("${AgentsStudioTestTags.GUARDRAILS_SAVE_COMPILED_PREFIX}$idx"),
                                    ) {
                                        Text("Save Rule", style = MaterialTheme.typography.labelLargeEmphasized)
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

@Composable
private fun RuleSimulateSection(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    simKind: String,
    onSelectKind: (String) -> Unit,
    simContext: String,
    onSelectContext: (String) -> Unit,
    simAccess: String,
    onSelectAccess: (String) -> Unit,
    simTarget: String,
    onTargetChanged: (String) -> Unit,
    isSimulating: Boolean,
    simulationResult: ApprovalRuleSimulateResponse?,
    onSimulate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(
            onClick = onToggleExpanded,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .testTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_TOGGLE),
        ) {
            Icon(
                imageVector = Icons.Rounded.Science,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Test / Simulate action",
                style = MaterialTheme.typography.titleSmallEmphasized,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse simulation tool" else "Expand simulation tool",
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = HyloMotion.disclosureEnter(),
            exit = HyloMotion.disclosureExit(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Check which tier and standing rule would match before running a command, path, host, or tool.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val kindOptions = listOf(
                        ApprovalRuleItem.KIND_COMMAND to "Command",
                        ApprovalRuleItem.KIND_ACCESS to "Access",
                        ApprovalRuleItem.KIND_NETWORK to "Network",
                        ApprovalRuleItem.KIND_TOOL to "Tool",
                    )
                    for ((wire, label) in kindOptions) {
                        FilterChip(
                            selected = simKind == wire,
                            onClick = { onSelectKind(wire) },
                            label = { Text(label) },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = simContext == ApprovalRuleItem.CONTEXT_INTERACTIVE,
                        onClick = { onSelectContext(ApprovalRuleItem.CONTEXT_INTERACTIVE) },
                        label = { Text("Interactive") },
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    )
                    FilterChip(
                        selected = simContext == ApprovalRuleItem.CONTEXT_BACKGROUND_ROUTINE,
                        onClick = { onSelectContext(ApprovalRuleItem.CONTEXT_BACKGROUND_ROUTINE) },
                        label = { Text("Routines") },
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    )
                }

                if (simKind == ApprovalRuleItem.KIND_ACCESS) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = simAccess == "read",
                            onClick = { onSelectAccess("read") },
                            label = { Text("Read") },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                        FilterChip(
                            selected = simAccess == "read_write",
                            onClick = { onSelectAccess("read_write") },
                            label = { Text("Read & Write") },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }

                OutlinedTextField(
                    value = simTarget,
                    onValueChange = onTargetChanged,
                    singleLine = true,
                    label = {
                        Text(
                            when (simKind) {
                                ApprovalRuleItem.KIND_ACCESS -> "File path"
                                ApprovalRuleItem.KIND_NETWORK -> "Host"
                                ApprovalRuleItem.KIND_TOOL -> "Tool name"
                                else -> "Shell command"
                            },
                        )
                    },
                    placeholder = {
                        Text(
                            when (simKind) {
                                ApprovalRuleItem.KIND_ACCESS -> "~/notes/todo.md"
                                ApprovalRuleItem.KIND_NETWORK -> "api.github.com"
                                ApprovalRuleItem.KIND_TOOL -> "browser.navigate"
                                else -> "git status"
                            },
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_INPUT),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(
                        onClick = onSimulate,
                        enabled = !isSimulating && simTarget.isNotBlank(),
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_BUTTON),
                    ) {
                        Text(
                            text = if (isSimulating) "Testing..." else "Simulate",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }

                if (simulationResult != null) {
                    Surface(
                        shape = HyloShapeTokens.Medium,
                        color = if (simulationResult.tier0Blocked ||
                            simulationResult.effect.equals(ApprovalRuleItem.EFFECT_DENY, ignoreCase = true)
                        ) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_RESULT),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = simulationResult.resolvedDecisionLabel(),
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                )
                                val rawTier = simulationResult.tier.trim()
                                if (rawTier.isNotBlank()) {
                                    val tierDisplay = if (rawTier.startsWith("tier", ignoreCase = true)) {
                                        rawTier
                                    } else {
                                        "Tier $rawTier"
                                    }
                                    Text(
                                        text = tierDisplay,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                    )
                                }
                            }
                            if (!simulationResult.matchedRuleLabel.isNullOrBlank()) {
                                Text(
                                    text = "Matched rule: ${simulationResult.matchedRuleLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            if (simulationResult.reason.isNotBlank()) {
                                Text(
                                    text = simulationResult.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
