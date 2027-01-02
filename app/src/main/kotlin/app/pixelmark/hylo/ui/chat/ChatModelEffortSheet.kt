@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColors
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.ModelCapabilities
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.ReasoningEffortLadder
import java.util.Locale
import kotlin.math.roundToInt

internal fun modelStarKey(providerSlug: String, modelId: String): String =
    "${providerSlug.trim().lowercase(Locale.ROOT)}::$modelId"

private fun sheetHairlineColor(colorScheme: ColorScheme): Color =
    colorScheme.outlineVariant.copy(alpha = 0.58f)

private fun sheetMetaInk(colorScheme: ColorScheme): Color =
    colorScheme.onSurfaceVariant.copy(alpha = 0.78f)

/**
 * Two-step Model & Thinking Effort bottom sheet:
 * - Step 1 opens directly to session context, inline Thinking Effort slider + stop chips, and a
 *   single navigation row for the current model.
 * - Step 2 slides in-place to a searchable model chooser with persisted Favorites and collapsible
 *   provider accordions.
 */
@Composable
internal fun TwoStepModelEffortSheet(
    profileName: String,
    agentDisplayName: String = "",
    agentShapeId: AgentShapeId = AgentShapeId.DEFAULT,
    agentSeedColorArgb: Int? = null,
    workspaceLocation: String? = null,
    currentModel: String,
    activeProviderSlug: String,
    currentModelCapabilities: ModelCapabilities?,
    currentReasoningEffort: String,
    currentReasoningWire: String,
    availableReasoningEfforts: List<String>?,
    isSwitchingReasoning: Boolean,
    providers: List<ModelOptionProvider>,
    starredModels: List<String> = emptyList(),
    usageSummary: ContextUsageSummary = ContextUsageSummary(),
    compactionCount: Int = 0,
    isLoading: Boolean,
    isSwitching: Boolean,
    initialOpenModelStep: Boolean = false,
    pendingDeferredSwitch: PendingDeferredSwitch? = null,
    onDismissDeferredSwitch: () -> Unit = {},
    onRefresh: () -> Unit,
    onSelectModel: (modelId: String, providerSlug: String?) -> Unit,
    onSelectReasoningEffort: (String?) -> Unit,
    onToggleStarModel: (String) -> Unit = {},
    onOpenUsageDetails: (() -> Unit)? = null,
    onSwitchAgent: (() -> Unit)? = null,
    onOpenRename: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val calmerMotion = LocalHyloCalmerMotion.current
    var choosingModel by rememberSaveable(initialOpenModelStep) { mutableStateOf(initialOpenModelStep) }

    BackHandler(enabled = choosingModel) {
        choosingModel = false
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET),
    ) {
        val spatialFastInt = HyloMotion.spatialFast<androidx.compose.ui.unit.IntOffset>()
        val effectsFastFloat = HyloMotion.effectsFast<Float>()
        AnimatedContent(
            targetState = choosingModel,
            transitionSpec = {
                if (calmerMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (targetState) {
                    (slideInHorizontally(animationSpec = spatialFastInt) { it / 5 } +
                        fadeIn(animationSpec = effectsFastFloat)) togetherWith
                        (slideOutHorizontally(animationSpec = spatialFastInt) { -it / 6 } +
                            fadeOut(animationSpec = effectsFastFloat))
                } else {
                    (slideInHorizontally(animationSpec = spatialFastInt) { -it / 5 } +
                        fadeIn(animationSpec = effectsFastFloat)) togetherWith
                        (slideOutHorizontally(animationSpec = spatialFastInt) { it / 6 } +
                            fadeOut(animationSpec = effectsFastFloat))
                }
            },
            label = "model_effort_two_step",
        ) { inModelStep ->
            if (!inModelStep) {
                QuickEffortOverviewStep(
                    profileName = profileName,
                    agentDisplayName = agentDisplayName,
                    agentShapeId = agentShapeId,
                    agentSeedColorArgb = agentSeedColorArgb,
                    workspaceLocation = workspaceLocation,
                    currentModel = currentModel,
                    activeProviderSlug = activeProviderSlug,
                    currentModelCapabilities = currentModelCapabilities,
                    currentReasoningEffort = currentReasoningEffort,
                    currentReasoningWire = currentReasoningWire,
                    availableReasoningEfforts = availableReasoningEfforts,
                    isSwitchingReasoning = isSwitchingReasoning,
                    providers = providers,
                    usageSummary = usageSummary,
                    compactionCount = compactionCount,
                    pendingDeferredSwitch = pendingDeferredSwitch,
                    onDismissDeferredSwitch = onDismissDeferredSwitch,
                    onSelectReasoningEffort = onSelectReasoningEffort,
                    onOpenModelStep = { choosingModel = true },
                    onOpenUsageDetails = onOpenUsageDetails,
                    onSwitchAgent = onSwitchAgent,
                    onOpenRename = onOpenRename,
                    onDismiss = onDismiss,
                )
            } else {
                ModelChooserStep(
                    currentModel = currentModel,
                    activeProviderSlug = activeProviderSlug,
                    currentReasoningEffort = currentReasoningEffort,
                    providers = providers,
                    starredModels = starredModels,
                    isLoading = isLoading,
                    isSwitching = isSwitching,
                    pendingDeferredSwitch = pendingDeferredSwitch,
                    onDismissDeferredSwitch = onDismissDeferredSwitch,
                    onBack = { choosingModel = false },
                    onRefresh = onRefresh,
                    onSelectModel = { modelId, providerSlug ->
                        onSelectModel(modelId, providerSlug)
                    },
                    onToggleStarModel = onToggleStarModel,
                )
            }
        }
    }
}

@Composable
internal fun QueuedDeferredSwitchBanner(
    pending: PendingDeferredSwitch,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Medium,
        color = colorScheme.secondaryContainer.copy(alpha = 0.72f),
        contentColor = colorScheme.onSecondaryContainer,
        border = BorderStroke(1.dp, colorScheme.secondary.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_QUEUED_SWITCH_CHIP),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_model_switches_after_reply, pending.summaryLabel),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(ChatTestTags.CHAT_QUEUED_SWITCH_DISMISS),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.chat_model_cancel_queued_switch_cd),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickEffortOverviewStep(
    profileName: String,
    agentDisplayName: String,
    agentShapeId: AgentShapeId,
    agentSeedColorArgb: Int?,
    workspaceLocation: String?,
    currentModel: String,
    activeProviderSlug: String,
    currentModelCapabilities: ModelCapabilities?,
    currentReasoningEffort: String,
    currentReasoningWire: String,
    availableReasoningEfforts: List<String>?,
    isSwitchingReasoning: Boolean,
    providers: List<ModelOptionProvider>,
    usageSummary: ContextUsageSummary,
    compactionCount: Int,
    pendingDeferredSwitch: PendingDeferredSwitch? = null,
    onDismissDeferredSwitch: () -> Unit = {},
    onSelectReasoningEffort: (String?) -> Unit,
    onOpenModelStep: () -> Unit,
    onOpenUsageDetails: (() -> Unit)?,
    onSwitchAgent: (() -> Unit)?,
    onOpenRename: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    val sheetBrand = remember(currentModel, activeProviderSlug) {
        resolveModelProviderBrand(currentModel, activeProviderSlug)
    }
    val isAdjustable = availableReasoningEfforts != null && currentModelCapabilities?.reasoning != false
    val normalizedCurrent = ReasoningEffortLadder.normalizeForDisplay(currentReasoningEffort)
    val wireLabel = ReasoningEffortLadder.normalizeForDisplay(currentReasoningWire)
    val isPinned = isAdjustable && normalizedCurrent.isNotEmpty()
    val isWireClamped = isAdjustable &&
        normalizedCurrent.isNotEmpty() &&
        wireLabel.isNotEmpty() &&
        normalizedCurrent != wireLabel
    val activeProviderDisplay = remember(providers, activeProviderSlug) {
        providers.firstOrNull { it.slug.equals(activeProviderSlug, ignoreCase = true) }
            ?.name
            ?.takeIf { it.isNotBlank() }
            ?: activeProviderSlug.takeIf { it.isNotBlank() }
    }
    val shortModelName = currentModel.substringAfterLast('/').ifBlank { "Profile default" }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
    ) {
        if (pendingDeferredSwitch?.hasAny == true) {
            item(key = "effort_step_deferred_switch") {
                QueuedDeferredSwitchBanner(
                    pending = pendingDeferredSwitch,
                    onDismiss = onDismissDeferredSwitch,
                )
            }
        }
        if (profileName.isNotBlank() || !workspaceLocation.isNullOrBlank() || onSwitchAgent != null) {
            item(key = "effort_step_agent_header") {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, sheetHairlineColor(colorScheme)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BotAvatarWithProviderBadge(
                            displayName = agentDisplayName.ifBlank { profileName },
                            shapeId = agentShapeId,
                            seedColorArgb = agentSeedColorArgb,
                            brand = sheetBrand,
                            isRunning = false,
                            avatarSize = 40.dp,
                            badgeSize = 16.dp,
                            showProviderBadge = true,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = buildString {
                                    if (agentDisplayName.isNotBlank()) {
                                        append(agentDisplayName)
                                        append(" · ")
                                    }
                                    append("@")
                                    append(profileName.ifBlank { "default" })
                                },
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!workspaceLocation.isNullOrBlank()) {
                                Text(
                                    text = workspaceLocation,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = sheetMetaInk(colorScheme),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (onSwitchAgent != null) {
                            TextButton(
                                onClick = onSwitchAgent,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text(
                                    text = stringResource(R.string.chat_model_switch_agent),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (usageSummary.badgeLabel != null || onOpenUsageDetails != null) {
            item(key = "effort_step_context") {
                val contextPct = usageSummary.resolvedPercent ?: 0
                val contextText = usageSummary.badgeLabel ?: "0%"
                val semanticColors = LocalHyloSemanticColors.current
                val contextAccent = when {
                    contextPct >= 88 -> colorScheme.error
                    contextPct >= 70 -> semanticColors.warning
                    else -> colorScheme.primary
                }
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, sheetHairlineColor(colorScheme)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .clip(HyloShapeTokens.Medium)
                        .then(
                            if (onOpenUsageDetails != null) {
                                Modifier.clickable(role = Role.Button, onClick = onOpenUsageDetails)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_model_context_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = colorScheme.onSurface,
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(HyloShapeTokens.Full)
                                .background(sheetHairlineColor(colorScheme)),
                        ) {
                            if (contextPct > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth((contextPct / 100f).coerceIn(0.03f, 1f))
                                        .fillMaxHeight()
                                        .clip(HyloShapeTokens.Full)
                                        .background(contextAccent),
                                )
                            }
                        }
                        Text(
                            text = contextText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = sheetMetaInk(colorScheme),
                        )
                        if (compactionCount > 0) {
                            val compactionDesc = pluralStringResource(
                                R.plurals.chat_model_compactions_count,
                                compactionCount,
                                compactionCount,
                            )
                            Surface(
                                shape = HyloShapeTokens.ExtraSmall,
                                color = colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, sheetHairlineColor(colorScheme)),
                                modifier = Modifier.semantics {
                                    contentDescription = compactionDesc
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.chat_model_compaction_badge, compactionCount),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = sheetMetaInk(colorScheme),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "effort_step_title") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_model_for_this_chat_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.chat_model_for_this_chat_subtitle, profileName),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Step 1 primary control: Inline Thinking Effort slider + tappable stop pills (zero nested dialogs)
        item(key = "effort_step_reasoning") {
            Surface(
                shape = HyloShapeTokens.Large,
                color = colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, sheetHairlineColor(colorScheme)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ChatTestTags.CHAT_REASONING_SECTION),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_REASONING_PICKER_BUTTON),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isPinned) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                            contentColor = if (isPinned) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Psychology,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.chat_model_thinking_level_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = when {
                                    !isAdjustable -> stringResource(R.string.chat_model_thinking_unavailable_for, shortModelName)
                                    isWireClamped -> stringResource(
                                        R.string.chat_model_thinking_sends,
                                        ReasoningEffortLadder.shortLabel(wireLabel),
                                    )
                                    normalizedCurrent.isEmpty() -> stringResource(R.string.chat_model_thinking_uses_default, profileName)
                                    else -> stringResource(R.string.chat_model_thinking_pinned)
                                },
                                style = if (isWireClamped) {
                                    MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily)
                                } else {
                                    MaterialTheme.typography.bodySmall
                                },
                                color = if (isWireClamped) colorScheme.primary else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = if (isPinned) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                            contentColor = if (isPinned) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                        ) {
                            Text(
                                text = when {
                                    isSwitchingReasoning -> stringResource(R.string.chat_model_saving)
                                    !isAdjustable -> stringResource(R.string.chat_model_unavailable)
                                    else -> ReasoningEffortLadder.shortLabel(normalizedCurrent)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    if (isAdjustable && !availableReasoningEfforts.isNullOrEmpty()) {
                        val stops: List<String?> = remember(availableReasoningEfforts) {
                            listOf(null) + availableReasoningEfforts
                        }
                        val selectedIndex = remember(stops, normalizedCurrent) {
                            if (normalizedCurrent.isEmpty()) 0
                            else stops.indexOfFirst { it == normalizedCurrent }.coerceAtLeast(0)
                        }
                        var sliderValue by remember(selectedIndex, stops.size) {
                            mutableFloatStateOf(selectedIndex.toFloat())
                        }
                        @Suppress("DEPRECATION")
                        Slider(
                            value = sliderValue,
                            onValueChange = { next -> sliderValue = next },
                            valueRange = 0f..stops.lastIndex.toFloat(),
                            steps = (stops.size - 2).coerceAtLeast(0),
                            onValueChangeFinished = {
                                val pickedIdx = sliderValue.roundToInt().coerceIn(0, stops.lastIndex)
                                val picked = stops[pickedIdx]
                                val currentVal = normalizedCurrent.ifEmpty { null }
                                if (picked != currentVal && !isSwitchingReasoning) {
                                    haptics(HyloHapticEvent.TICK)
                                    onSelectReasoningEffort(picked)
                                }
                            },
                            enabled = !isSwitchingReasoning,
                            colors = SliderDefaults.colors(
                                thumbColor = colorScheme.primary,
                                activeTrackColor = colorScheme.primary,
                                inactiveTrackColor = colorScheme.surfaceContainerHighest,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(ChatTestTags.CHAT_MODEL_EFFORT_SLIDER),
                        )

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            stops.forEach { level ->
                                val isSelected = if (level == null) normalizedCurrent.isEmpty() else normalizedCurrent == level
                                val tagSuffix = level ?: "default"
                                val chipLabel = if (level == null) "Default" else ReasoningEffortLadder.shortLabel(level)
                                Surface(
                                    shape = HyloShapeTokens.Full,
                                    color = if (isSelected) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (isSelected) {
                                        colorScheme.onPrimaryContainer
                                    } else {
                                        colorScheme.onSurfaceVariant
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f))
                                    } else {
                                        BorderStroke(1.dp, sheetHairlineColor(colorScheme))
                                    },
                                    modifier = Modifier
                                        .clip(HyloShapeTokens.Full)
                                        .clickable(
                                            enabled = !isSwitchingReasoning,
                                            role = Role.RadioButton,
                                        ) {
                                            haptics(HyloHapticEvent.TICK)
                                            onSelectReasoningEffort(level)
                                        }
                                        .semantics { selected = isSelected }
                                        .testTag("${ChatTestTags.CHAT_REASONING_CHIP_PREFIX}$tagSuffix"),
                                ) {
                                    Text(
                                        text = chipLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Single navigation row to open Step 2 (Model Chooser)
        item(key = "effort_step_open_models") {
            val isDark = colorScheme.surface.luminance() < 0.5f
            Surface(
                shape = HyloShapeTokens.Large,
                color = colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, sheetHairlineColor(colorScheme)),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(HyloShapeTokens.Large)
                    .clickable(role = Role.Button, onClick = onOpenModelStep)
                    .testTag(ChatTestTags.CHAT_MODEL_STEP_OPEN_MODELS),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHighest,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            ProviderLogoGlyph(
                                brand = sheetBrand,
                                tint = sheetBrand.accentColor(isDark = isDark),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = shortModelName,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = activeProviderDisplay?.let {
                                stringResource(R.string.chat_model_provider_switch_model, it)
                            } ?: stringResource(R.string.chat_model_switch_model),
                            style = MaterialTheme.typography.bodySmall,
                            color = sheetMetaInk(colorScheme),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.chat_model_choose_model_cd),
                        tint = sheetMetaInk(colorScheme),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (onOpenRename != null) {
            item(key = "effort_step_rename") {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenRename()
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.chat_model_rename_session), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
internal fun ModelChooserStep(
    currentModel: String,
    activeProviderSlug: String,
    currentReasoningEffort: String,
    providers: List<ModelOptionProvider>,
    starredModels: List<String>,
    isLoading: Boolean,
    isSwitching: Boolean,
    pendingDeferredSwitch: PendingDeferredSwitch? = null,
    onDismissDeferredSwitch: () -> Unit = {},
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectModel: (modelId: String, providerSlug: String?) -> Unit,
    onToggleStarModel: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val query = searchQuery.trim()
    val normalizedCurrentModel = currentModel.trim()
    val starredSet = remember(starredModels) { starredModels.toSet() }

    val defaultExpandedProvider = remember(providers, activeProviderSlug) {
        providers.firstOrNull {
            activeProviderSlug.isNotBlank() && it.slug.equals(activeProviderSlug, ignoreCase = true)
        }?.slug ?: providers.firstOrNull()?.slug
    }
    var expandedProviders by remember(defaultExpandedProvider) {
        mutableStateOf(setOfNotNull(defaultExpandedProvider))
    }
    var expandedCatalogProviders by rememberSaveable { mutableStateOf(emptySet<String>()) }

    val fullFilteredProviders = remember(providers, query) {
        providers.mapNotNull { provider ->
            val orderedModels = buildList {
                provider.featuredModels.orEmpty().forEach { m ->
                    if (m.isNotBlank() && m !in this) add(m)
                }
                provider.models.forEach { m ->
                    if (m.isNotBlank() && m !in this) add(m)
                }
            }
            val matches = if (query.isEmpty()) {
                orderedModels
            } else {
                orderedModels.filter { modelId ->
                    modelId.contains(query, ignoreCase = true) ||
                        provider.name.contains(query, ignoreCase = true) ||
                        provider.slug.contains(query, ignoreCase = true)
                }
            }
            if (matches.isEmpty()) null else provider to matches
        }
    }

    val filteredProviders = remember(fullFilteredProviders, query, expandedCatalogProviders) {
        fullFilteredProviders.map { (provider, allMatches) ->
            val shown = if (query.isEmpty() && allMatches.size > 40 && provider.slug !in expandedCatalogProviders) {
                allMatches.take(40)
            } else {
                allMatches
            }
            Triple(provider, shown, allMatches.size)
        }
    }

    val favoriteEntries = remember(fullFilteredProviders, starredModels) {
        if (starredModels.isEmpty()) {
            emptyList()
        } else {
            val lookup = buildMap<String, Pair<ModelOptionProvider, String>> {
                for ((provider, models) in fullFilteredProviders) {
                    for (modelId in models) {
                        put(modelStarKey(provider.slug, modelId), provider to modelId)
                    }
                }
            }
            starredModels.mapNotNull { key -> lookup[key] }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 620.dp)
            .imePadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_MODEL_STEP_BACK),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.chat_model_back_to_thinking_cd),
                    tint = colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.chat_model_models_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            val effortDisplay = ReasoningEffortLadder.normalizeForDisplay(currentReasoningEffort)
            if (effortDisplay.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.chat_model_thinking_short,
                        ReasoningEffortLadder.shortLabel(effortDisplay),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = sheetMetaInk(colorScheme),
                )
            }
        }

        if (pendingDeferredSwitch?.hasAny == true) {
            QueuedDeferredSwitchBanner(
                pending = pendingDeferredSwitch,
                onDismiss = onDismissDeferredSwitch,
            )
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.chat_model_search_placeholder)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.chat_model_clear_search_cd))
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = HyloShapeTokens.Full,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ChatTestTags.CHAT_MODEL_PICKER_SEARCH),
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
        ) {
            if (isLoading && filteredProviders.isEmpty()) {
                item(key = "chooser_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(32.dp),
                            contentDescription = stringResource(R.string.chat_model_loading_cd),
                        )
                    }
                }
            } else if (filteredProviders.isEmpty()) {
                item(key = "chooser_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (query.isNotEmpty()) {
                                stringResource(R.string.chat_model_no_matches, query)
                            } else {
                                stringResource(R.string.chat_model_none_available)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text(stringResource(R.string.chat_model_refresh_models))
                        }
                    }
                }
            } else {
                if (favoriteEntries.isNotEmpty()) {
                    item(key = "favorites_hdr") {
                        Text(
                            text = stringResource(R.string.chat_model_favorites_heading),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                    item(key = "favorites_group") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            favoriteEntries.forEachIndexed { index, (provider, modelId) ->
                                val starKey = modelStarKey(provider.slug, modelId)
                                val isSelected = isModelRowSelected(
                                    normalizedCurrentModel = normalizedCurrentModel,
                                    activeProviderSlug = activeProviderSlug,
                                    providerSlug = provider.slug,
                                    modelId = modelId,
                                )
                                ModelPickerSegmentedRow(
                                    index = index,
                                    count = favoriteEntries.size,
                                    modelId = modelId,
                                    providerSubtitle = provider.name.ifBlank { provider.slug },
                                    isSelected = isSelected,
                                    isStarred = true,
                                    enabled = !isSwitching,
                                    rowTag = "${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}fav_${provider.slug}_$modelId",
                                    starTag = "${ChatTestTags.CHAT_MODEL_STAR_PREFIX}fav_$starKey",
                                    onSelect = {
                                        haptics(HyloHapticEvent.TICK)
                                        onSelectModel(modelId, provider.slug.takeIf { it.isNotBlank() })
                                    },
                                    onToggleStar = {
                                        haptics(HyloHapticEvent.TICK)
                                        onToggleStarModel(starKey)
                                    },
                                )
                            }
                        }
                    }
                }

                for ((provider, models, totalCount) in filteredProviders) {
                    val isOpen = query.isNotEmpty() || provider.slug in expandedProviders
                    item(key = "provider_hdr_${provider.slug}") {
                        val headerBrand = remember(provider.slug) {
                            resolveModelProviderBrand("", provider.slug)
                        }
                        val headerIsDark = colorScheme.surface.luminance() < 0.5f
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (isOpen) 180f else 0f,
                            animationSpec = HyloMotion.spatialFast(),
                            label = "provider_chevron_${provider.slug}",
                        )
                        val providerStateDesc = stringResource(
                            if (isOpen) R.string.chat_model_expanded else R.string.chat_model_collapsed,
                        )
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, sheetHairlineColor(colorScheme)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .clip(HyloShapeTokens.Medium)
                                .clickable(
                                    enabled = query.isEmpty(),
                                    role = Role.Button,
                                ) {
                                    expandedProviders = if (provider.slug in expandedProviders) {
                                        expandedProviders - provider.slug
                                    } else {
                                        expandedProviders + provider.slug
                                    }
                                }
                                .semantics {
                                    stateDescription = providerStateDesc
                                }
                                .testTag("${ChatTestTags.CHAT_MODEL_PROVIDER_TOGGLE_PREFIX}${provider.slug}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ProviderLogoGlyph(
                                    brand = headerBrand,
                                    tint = headerBrand.accentColor(isDark = headerIsDark),
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = provider.name.ifBlank { provider.slug },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (provider.slug.equals("nous", ignoreCase = true)) {
                                    Surface(
                                        shape = HyloShapeTokens.ExtraSmall,
                                        color = if (provider.authenticated == true) {
                                            colorScheme.primaryContainer
                                        } else {
                                            colorScheme.secondaryContainer
                                        },
                                        contentColor = if (provider.authenticated == true) {
                                            colorScheme.onPrimaryContainer
                                        } else {
                                            colorScheme.onSecondaryContainer
                                        },
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (provider.authenticated == true) {
                                                    R.string.chat_model_provider_active
                                                } else {
                                                    R.string.chat_model_provider_subscription
                                                },
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = totalCount.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = sheetMetaInk(colorScheme),
                                )
                                if (query.isEmpty()) {
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = sheetMetaInk(colorScheme),
                                        modifier = Modifier
                                            .size(18.dp)
                                            .rotate(chevronRotation),
                                    )
                                }
                            }
                        }
                    }

                    if (isOpen) {
                        item(key = "provider_group_${provider.slug}") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                models.forEachIndexed { index, modelId ->
                                    val starKey = modelStarKey(provider.slug, modelId)
                                    val isSelected = isModelRowSelected(
                                        normalizedCurrentModel = normalizedCurrentModel,
                                        activeProviderSlug = activeProviderSlug,
                                        providerSlug = provider.slug,
                                        modelId = modelId,
                                    )
                                    ModelPickerSegmentedRow(
                                        index = index,
                                        count = models.size,
                                        modelId = modelId,
                                        providerSubtitle = null,
                                        isSelected = isSelected,
                                        isStarred = starKey in starredSet,
                                        enabled = !isSwitching,
                                        rowTag = "${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}${provider.slug}_$modelId",
                                        starTag = "${ChatTestTags.CHAT_MODEL_STAR_PREFIX}$starKey",
                                        onSelect = {
                                            haptics(HyloHapticEvent.TICK)
                                            onSelectModel(modelId, provider.slug.takeIf { it.isNotBlank() })
                                        },
                                        onToggleStar = {
                                            haptics(HyloHapticEvent.TICK)
                                            onToggleStarModel(starKey)
                                        },
                                    )
                                }
                                if (query.isEmpty() && totalCount > 40 && provider.slug !in expandedCatalogProviders) {
                                    TextButton(
                                        onClick = {
                                            expandedCatalogProviders = expandedCatalogProviders + provider.slug
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag("chat_model_show_all_${provider.slug}"),
                                    ) {
                                        Text(pluralStringResource(R.plurals.chat_model_show_all_models, totalCount, totalCount))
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

private fun isModelRowSelected(
    normalizedCurrentModel: String,
    activeProviderSlug: String,
    providerSlug: String,
    modelId: String,
): Boolean {
    val matchesModel = normalizedCurrentModel.equals(modelId, ignoreCase = true) ||
        normalizedCurrentModel.equals("$providerSlug/$modelId", ignoreCase = true)
    return matchesModel && (
        activeProviderSlug.isBlank() ||
            activeProviderSlug.equals(providerSlug, ignoreCase = true)
        )
}

@Composable
private fun ModelPickerSegmentedRow(
    index: Int,
    count: Int,
    modelId: String,
    providerSubtitle: String?,
    isSelected: Boolean,
    isStarred: Boolean,
    enabled: Boolean,
    rowTag: String,
    starTag: String,
    onSelect: () -> Unit,
    onToggleStar: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    SegmentedListItem(
        selected = isSelected,
        enabled = enabled,
        onClick = onSelect,
        shapes = ListItemDefaults.segmentedShapes(
            index = index,
            count = count,
        ),
        colors = ListItemDefaults.segmentedColors(
            containerColor = colorScheme.surfaceContainer,
            selectedContainerColor = colorScheme.primaryContainer,
            selectedContentColor = colorScheme.onPrimaryContainer,
            selectedTrailingContentColor = colorScheme.onPrimaryContainer,
        ),
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.chat_model_selected_cd),
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(starTag),
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = stringResource(
                            if (isStarred) {
                                R.string.chat_model_remove_favorite_cd
                            } else {
                                R.string.chat_model_add_favorite_cd
                            },
                        ),
                        tint = if (isStarred) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .testTag(rowTag),
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = modelId,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = HyloMonoFontFamily,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!providerSubtitle.isNullOrBlank()) {
                    Text(
                        text = providerSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = sheetMetaInk(colorScheme),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    )
}
