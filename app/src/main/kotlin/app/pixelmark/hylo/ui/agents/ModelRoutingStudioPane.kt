@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.agents

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.MoaModelSlot
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.ui.common.NousDeviceCodeCard

@Composable
fun ModelRoutingStudioPane(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    modifier: Modifier = Modifier,
    onLaunchExternalUrl: (String) -> Unit = {},
) {
    var pickerTargetScopeName by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerTargetTask by rememberSaveable { mutableStateOf("") }
    val pickerTargetScope: Pair<String, String>? = pickerTargetScopeName?.let { it to pickerTargetTask }
    var showAddCredentialDialog by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteCredentialProvider by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteCredentialIndex by rememberSaveable { mutableStateOf(-1) }
    val pendingDeleteCredential: Pair<String, Int>? = pendingDeleteCredentialProvider?.let {
        it to pendingDeleteCredentialIndex
    }
    var showAddFallbackDialog by rememberSaveable { mutableStateOf(false) }

    val moa = uiState.moaConfig
    var moaEnabled by rememberSaveable(
        moa?.enabled,
        moa?.aggregator?.provider,
        moa?.aggregator?.model,
        moa?.degradedReferencePolicy,
    ) { mutableStateOf(moa?.enabled ?: false) }
    var moaAggProvider by rememberSaveable(
        moa?.enabled,
        moa?.aggregator?.provider,
        moa?.aggregator?.model,
        moa?.degradedReferencePolicy,
    ) { mutableStateOf(moa?.aggregator?.provider.orEmpty()) }
    var moaAggModel by rememberSaveable(
        moa?.enabled,
        moa?.aggregator?.provider,
        moa?.aggregator?.model,
        moa?.degradedReferencePolicy,
    ) { mutableStateOf(moa?.aggregator?.model.orEmpty()) }
    var moaDegradedPolicy by rememberSaveable(
        moa?.enabled,
        moa?.aggregator?.provider,
        moa?.aggregator?.model,
        moa?.degradedReferencePolicy,
    ) { mutableStateOf(moa?.degradedReferencePolicy ?: "loud") }
    var moaRefs by remember(moa) { mutableStateOf(moa?.referenceModels.orEmpty()) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("routing_studio_list"),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header + Refresh
        item(key = "models_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Routing Studio · @${uiState.activeProfileName}",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Profile defaults, quotas, MoA, fallbacks & key pools",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshModelRouting(forceModelRefresh = true) },
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    if (uiState.isLoadingModels) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp), contentDescription = "Refreshing models")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh models and quotas",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Minimalist Grouped Account Quotas Card
        item(key = "quota_rings_hero") {
            AccountQuotasCard(
                metrics = uiState.quotaRings,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AgentsStudioTestTags.QUOTA_RINGS_CARD),
            )
        }

        if (uiState.nousGatewayAccount.supported) {
            item(key = "nous_portal_subscription") {
                NousGatewayAccountCard(
                    account = uiState.nousGatewayAccount,
                    machineDisplayName = uiState.machineDisplayName,
                    onStartSignIn = { viewModel.startGatewayNousLogin(onLaunchExternalUrl) },
                    onOpenBrowser = { url -> onLaunchExternalUrl(url) },
                    onCancelSignIn = viewModel::cancelGatewayNousLogin,
                    onDisconnect = viewModel::disconnectGatewayNousAccount,
                )
            }
        }

        // Profile Default Model & Capabilities Card
        item(key = "main_model_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Default Profile Model", style = MaterialTheme.typography.titleSmallEmphasized)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = uiState.activeProviderSlug.ifBlank { "auto" },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = uiState.activeModelId.ifBlank { "unconfigured" },
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                pickerTargetScopeName = "main"
                                pickerTargetTask = ""
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(AgentsStudioTestTags.MODELS_MAIN_PICKER_BUTTON),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Change", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }

                    val info = uiState.modelInfo
                    if (info != null && info.effectiveContextLength > 0L) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CapabilityPill(formatContextWindowLabel(info.effectiveContextLength))
                            if (info.capabilities.supportsTools == true) CapabilityPill("tools")
                            if (info.capabilities.supportsVision == true) CapabilityPill("vision")
                            if (info.capabilities.supportsReasoning == true) CapabilityPill("reasoning")
                        }
                    }
                }
            }
        }

        // Auxiliary Model Slots Card
        item(key = "auxiliary_models_card") {
            var showAllAuxTasks by rememberSaveable { mutableStateOf(false) }
            val allSlots = uiState.auxiliaryTasks
            val customSlots = remember(allSlots) {
                allSlots.filter { slot ->
                    formatAuxiliarySlotTarget(
                        provider = slot.provider,
                        model = slot.model,
                        effectiveProvider = slot.effective?.provider,
                        effectiveModel = slot.effective?.model,
                    ).second
                }
            }
            val collapsedSlots = remember(allSlots, customSlots) {
                if (customSlots.isNotEmpty() && customSlots.size < allSlots.size) {
                    customSlots
                } else {
                    allSlots.take(6)
                }
            }
            val canCollapse = allSlots.size > 6 && collapsedSlots.size < allSlots.size
            val visibleSlots = if (!canCollapse || showAllAuxTasks) allSlots else collapsedSlots

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Auxiliary Task Models",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            modifier = Modifier.weight(1f),
                        )
                        if (canCollapse) {
                            TextButton(
                                onClick = { showAllAuxTasks = !showAllAuxTasks },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = if (showAllAuxTasks) {
                                        if (customSlots.isNotEmpty() && customSlots.size < allSlots.size) {
                                            "Custom only (${customSlots.size})"
                                        } else {
                                            "Show less"
                                        }
                                    } else {
                                        "Show all (${allSlots.size})"
                                    },
                                )
                            }
                        }
                    }
                    if (allSlots.isEmpty()) {
                        Text(
                            text = "All auxiliary tasks inherit the main profile model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        visibleSlots.forEachIndexed { idx, slot ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            val (targetDisplay, isCustomized) = formatAuxiliarySlotTarget(
                                provider = slot.provider,
                                model = slot.model,
                                effectiveProvider = slot.effective?.provider,
                                effectiveModel = slot.effective?.model,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = formatAuxiliaryTaskTitle(slot.label, slot.task),
                                        style = MaterialTheme.typography.bodyMediumEmphasized,
                                    )
                                    Text(
                                        text = targetDisplay,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = if (isCustomized) HyloMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
                                        ),
                                        color = if (isCustomized) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isCustomized) {
                                    TextButton(
                                        onClick = { viewModel.resetAuxiliaryModel(slot.task) },
                                        enabled = !uiState.isSavingModels,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag("routing_aux_reset_${slot.task}"),
                                    ) {
                                        Text("Reset")
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        pickerTargetScopeName = "auxiliary"
                                        pickerTargetTask = slot.task
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text("Set")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Mixture of Agents (MoA) Card
        item(key = "moa_routing_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mixture of Agents (MoA)", style = MaterialTheme.typography.titleSmallEmphasized)
                            Text(
                                text = "Fan out to reference models & synthesize via aggregator",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = moaEnabled,
                            onCheckedChange = { moaEnabled = it },
                            modifier = Modifier
                                .semantics {
                                    contentDescription = "Enable or disable Mixture of Agents (MoA)"
                                }
                                .testTag(AgentsStudioTestTags.MODELS_MOA_TOGGLE),
                        )
                    }

                    OutlinedTextField(
                        value = moaAggProvider,
                        onValueChange = { moaAggProvider = it },
                        label = { Text("Aggregator provider") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = moaAggModel,
                        onValueChange = { moaAggModel = it },
                        label = { Text("Aggregator model") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Degraded policy:", style = MaterialTheme.typography.labelMedium)
                        listOf("loud" to "Loud", "silent" to "Silent").forEach { (policy, label) ->
                            FilterChip(
                                selected = moaDegradedPolicy == policy,
                                onClick = { moaDegradedPolicy = policy },
                                label = { Text(label) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Reference models (${moaRefs.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = {
                                pickerTargetScopeName = "moa_ref"
                                pickerTargetTask = ""
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("routing_moa_add_ref"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add model")
                        }
                    }
                    if (moaRefs.isEmpty()) {
                        Text(
                            text = "No reference models configured.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            moaRefs.forEach { ref ->
                                val modelLabel = when {
                                    ref.provider.isBlank() -> ref.model
                                    ref.model.startsWith("${ref.provider}/", ignoreCase = true) -> ref.model
                                    else -> "${ref.provider} / ${ref.model}"
                                }
                                Surface(
                                    onClick = {
                                        moaRefs = moaRefs.map { entry ->
                                            if (entry.provider == ref.provider && entry.model == ref.model) {
                                                entry.copy(enabled = !entry.enabled)
                                            } else {
                                                entry
                                            }
                                        }
                                    },
                                    shape = HyloShapeTokens.ExtraSmall,
                                    color = if (ref.enabled) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (ref.enabled) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 8.dp, end = 2.dp),
                                    ) {
                                        Text(
                                            text = if (ref.enabled) modelLabel else "$modelLabel (off)",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(vertical = 4.dp),
                                        )
                                        IconButton(
                                            onClick = {
                                                moaRefs = moaRefs.filterNot {
                                                    it.provider == ref.provider && it.model == ref.model
                                                }
                                            },
                                            modifier = Modifier
                                                .size(HyloMotion.MinimumTouchTarget)
                                                .testTag("routing_moa_remove_${ref.model}"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove $modelLabel",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val moaMissingEnabledRef = moaEnabled && moaRefs.none { it.enabled }
                    if (moaMissingEnabledRef) {
                        Text(
                            text = "Add at least one enabled reference model before enabling MoA.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("routing_moa_validation_error"),
                        )
                    }

                    Button(
                        onClick = {
                            viewModel.saveMoaConfig(
                                enabled = moaEnabled,
                                referenceModels = moaRefs,
                                aggregator = MoaModelSlot(
                                    provider = moaAggProvider.trim(),
                                    model = moaAggModel.trim(),
                                    enabled = true,
                                ),
                                degradedPolicy = moaDegradedPolicy,
                            )
                        },
                        enabled = !uiState.isSavingModels && !moaMissingEnabledRef,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(AgentsStudioTestTags.MODELS_MOA_SAVE_BUTTON),
                    ) {
                        Text("Save MoA config", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
            }
        }

        // Fallback Routing Chain Card
        item(key = "fallback_chain_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Fallback Providers", style = MaterialTheme.typography.titleSmallEmphasized)
                        TextButton(onClick = { showAddFallbackDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                    if (uiState.fallbackProviders.isEmpty()) {
                        Text(
                            text = "No fallback chain configured in config.yaml.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        var fallbackPendingRemovalIndex by rememberSaveable { mutableStateOf(-1) }
                        uiState.fallbackProviders.forEachIndexed { idx, entry ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.provider.ifBlank { "auto" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = entry.model,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { fallbackPendingRemovalIndex = idx },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove fallback")
                                }
                            }
                        }
                        val removeIdx = fallbackPendingRemovalIndex
                        val removeEntry = uiState.fallbackProviders.getOrNull(removeIdx)
                        if (removeEntry != null) {
                            val label = "${removeEntry.provider} / ${removeEntry.model}"
                            AlertDialog(
                                onDismissRequest = { fallbackPendingRemovalIndex = -1 },
                                title = { Text("Remove fallback provider?") },
                                text = { Text("Remove $label from the fallback routing chain?") },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            fallbackPendingRemovalIndex = -1
                                            val next = uiState.fallbackProviders.filterIndexed { i, _ -> i != removeIdx }
                                            viewModel.saveFallbackProviders(next)
                                        },
                                    ) {
                                        Text(
                                            text = "Remove",
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { fallbackPendingRemovalIndex = -1 }) {
                                        Text("Cancel")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // Credential Pool Status Card
        item(key = "credential_pool_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.LargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Credential Pool", style = MaterialTheme.typography.titleSmallEmphasized)
                        }
                        FilledTonalButton(
                            onClick = { showAddCredentialDialog = true },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(AgentsStudioTestTags.MODELS_CRED_POOL_ADD_BUTTON),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add key")
                        }
                    }

                    if (uiState.credentialPool.isEmpty()) {
                        Text(
                            text = "No pooled credentials configured yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        uiState.credentialPool.forEachIndexed { providerIdx, poolProvider ->
                            if (providerIdx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                            Text(
                                text = poolProvider.provider,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            poolProvider.entries.forEach { entry ->
                                val statusRaw = entry.lastStatus.ifBlank { "ready" }
                                val (statusBg, statusFg) = credentialPoolStatusColors(statusRaw)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = "#${entry.index} ${entry.label.ifBlank { entry.tokenPreview }}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = statusBg,
                                                contentColor = statusFg,
                                            ) {
                                                Text(
                                                    text = statusRaw.lowercase(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                            }
                                            Text(
                                                text = "${entry.requestCount} reqs",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            pendingDeleteCredentialProvider = poolProvider.provider
                                            pendingDeleteCredentialIndex = entry.index
                                        },
                                        modifier = Modifier.defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        ),
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove pooled key")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = pickerTargetScope
    if (target != null) {
        RoutingModelPickerSheet(
            title = when (target.first) {
                "main" -> "Profile Default Model"
                "moa_ref" -> "Add MoA Reference Model"
                else -> "Auxiliary: ${target.second}"
            },
            providers = uiState.modelProviders,
            onSelect = { provider, model ->
                pickerTargetScopeName = null
                pickerTargetTask = ""
                if (target.first == "moa_ref") {
                    if (moaRefs.none { it.provider.equals(provider, ignoreCase = true) && it.model == model }) {
                        moaRefs = moaRefs + MoaModelSlot(provider = provider, model = model, enabled = true)
                    }
                } else {
                    viewModel.assignModel(
                        scope = target.first,
                        provider = provider,
                        model = model,
                        task = target.second,
                    )
                }
            },
            onDismiss = {
                pickerTargetScopeName = null
                pickerTargetTask = ""
            },
        )
    }

    if (showAddCredentialDialog) {
        AddCredentialPoolDialog(
            onConfirm = { provider, key, label ->
                showAddCredentialDialog = false
                viewModel.addCredentialPoolKey(provider, key, label)
            },
            onDismiss = { showAddCredentialDialog = false },
        )
    }

    if (showAddFallbackDialog) {
        AddFallbackDialog(
            onConfirm = { provider, model ->
                showAddFallbackDialog = false
                viewModel.saveFallbackProviders(
                    uiState.fallbackProviders + FallbackProviderEntry(provider, model),
                )
            },
            onDismiss = { showAddFallbackDialog = false },
        )
    }

    val credToDelete = pendingDeleteCredential
    if (credToDelete != null) {
        AlertDialog(
            onDismissRequest = {
                pendingDeleteCredentialProvider = null
                pendingDeleteCredentialIndex = -1
            },
            title = { Text("Remove pooled API key?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Remove key #${credToDelete.second} from ${credToDelete.first}?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteCredentialProvider = null
                        pendingDeleteCredentialIndex = -1
                        viewModel.deleteCredentialPoolKey(credToDelete.first, credToDelete.second)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingDeleteCredentialProvider = null
                        pendingDeleteCredentialIndex = -1
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val pendingConfirm = uiState.pendingModelConfirm
    if (pendingConfirm != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingModelAssignment,
            title = { Text("Confirm model change", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = { Text(pendingConfirm.message) },
            confirmButton = {
                Button(onClick = viewModel::confirmPendingModelAssignment) {
                    Text("Switch model")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPendingModelAssignment) {
                    Text("Cancel")
                }
            },
        )
    }
}

private val AUX_TASK_ACRONYMS = setOf(
    "MCP", "QA", "UI", "UX", "AI", "ML", "API", "DB", "CI", "CD", "JSON", "SQL", "LLM", "MOA",
)

internal fun formatContextWindowLabel(contextLength: Long): String {
    if (contextLength >= 1_000_000L) {
        val binaryMegs = (contextLength / 1_048_576.0).roundToInt()
        val nearestMillion = (contextLength / 1_000_000.0).roundToInt()
        return when {
            binaryMegs > 0 && abs(contextLength - binaryMegs * 1_048_576L) <= 65_536L ->
                "ctx ${binaryMegs}M"
            contextLength % 1_000_000L == 0L ->
                "ctx ${nearestMillion}M"
            else -> {
                val tenths = ((contextLength / 1_000_000.0) * 10.0).roundToInt()
                if (tenths % 10 == 0) "ctx ${tenths / 10}M" else "ctx ${tenths / 10}.${tenths % 10}M"
            }
        }
    }
    return "ctx ${contextLength / 1000}k"
}

internal fun formatAuxiliaryTaskTitle(label: String?, taskKey: String): String {
    val trimmedLabel = label?.trim().orEmpty()
    if (trimmedLabel.isNotEmpty() && !trimmedLabel.contains('_') && trimmedLabel.any { it.isUpperCase() || it == ' ' }) {
        return trimmedLabel
    }
    val raw = trimmedLabel.ifBlank { taskKey.trim() }
    if (raw.isEmpty()) return "Auxiliary"
    return raw.split(Regex("[_\\-\\s]+"))
        .filter { it.isNotBlank() }
        .joinToString(" ") { token ->
            val upper = token.uppercase()
            if (upper in AUX_TASK_ACRONYMS) upper else token.lowercase().replaceFirstChar { it.uppercase() }
        }
}

internal fun formatAuxiliarySlotTarget(
    provider: String,
    model: String,
    effectiveProvider: String?,
    effectiveModel: String?,
): Pair<String, Boolean> {
    val p = provider.trim().ifBlank { effectiveProvider?.trim().orEmpty() }
    val m = model.trim().ifBlank { effectiveModel?.trim().orEmpty() }
    val pAuto = p.isBlank() || p.equals("auto", ignoreCase = true)
    val mAuto = m.isBlank() || m.equals("auto", ignoreCase = true)
    return when {
        pAuto && mAuto -> "Auto (inherits default)" to false
        pAuto -> m to true
        mAuto -> "$p · auto" to true
        m.startsWith("$p/", ignoreCase = true) -> m to true
        else -> "$p / $m" to true
    }
}

@Composable
private fun credentialPoolStatusColors(status: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    return when (status.trim().lowercase()) {
        "dead", "error", "failed", "invalid" ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        "exhausted", "rate_limited", "cooldown", "throttled" ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
}

@Composable
private fun CapabilityPill(label: String) {
    Surface(
        shape = HyloShapeTokens.ExtraSmall,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun RoutingModelPickerSheet(
    title: String,
    providers: List<ModelOptionProvider>,
    onSelect: (provider: String, model: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val haptics = rememberHyloHaptics()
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter models or providers...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            val needle = query.trim().lowercase()
            val filteredSections = remember(providers, needle) {
                providers.mapNotNull { provider ->
                    val allModels = (provider.featuredModels.orEmpty() + provider.models).distinct()
                        .filter {
                            needle.isEmpty() ||
                                it.lowercase().contains(needle) ||
                                provider.name.lowercase().contains(needle) ||
                                provider.slug.lowercase().contains(needle)
                        }
                    if (allModels.isEmpty()) null else provider to allModels
                }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .testTag("routing_model_picker_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filteredSections.forEach { (provider, allModels) ->
                    item(key = "hdr_${provider.slug}") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                        ) {
                            Text(
                                text = provider.name.ifBlank { provider.slug },
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "(${allModels.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (provider.slug.equals("nous", ignoreCase = true)) {
                                Surface(
                                    shape = HyloShapeTokens.ExtraSmall,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ) {
                                    Text(
                                        text = "Subscription",
                                        style = MaterialTheme.typography.labelSmallEmphasized,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    items(
                        items = allModels,
                        key = { modelId -> "opt_${provider.slug}_$modelId" },
                    ) { modelId ->
                        OutlinedButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onSelect(provider.slug, modelId)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("routing_model_opt_${provider.slug}_$modelId"),
                        ) {
                            Text(
                                text = modelId,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCredentialPoolDialog(
    onConfirm: (provider: String, apiKey: String, label: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var provider by rememberSaveable { mutableStateOf("openrouter") }
    var apiKey by remember { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    val haptics = rememberHyloHaptics()

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        secure = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Add pooled API key",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = provider,
                onValueChange = { provider = it },
                label = { Text("Provider slug") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API key") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onConfirm(provider, apiKey, label.trim().takeIf { it.isNotEmpty() })
                    },
                    enabled = provider.trim().isNotEmpty() && apiKey.trim().isNotEmpty(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Add key", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

@Composable
private fun AddFallbackDialog(
    onConfirm: (provider: String, model: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var provider by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add fallback model", style = MaterialTheme.typography.titleLargeEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = provider,
                    onValueChange = { provider = it },
                    label = { Text("Provider slug") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(provider, model) },
                enabled = provider.trim().isNotEmpty() && model.trim().isNotEmpty(),
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun AccountQuotasCard(
    metrics: List<QuotaRingMetric>,
    modifier: Modifier = Modifier,
) {
    val groups = remember(metrics) {
        val map = LinkedHashMap<String, MutableList<QuotaRingMetric>>()
        for (metric in metrics) {
            val key = metric.groupLabel.ifBlank { metric.subtitle.ifBlank { "Account" } }
            map.getOrPut(key) { mutableListOf() }.add(metric)
        }
        map.entries.toList()
    }
    val hasUsedPercent = remember(metrics) { metrics.any { it.isUsedPercent } }

    Surface(
        modifier = modifier,
        shape = HyloShapeTokens.LargeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Account Quotas",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (hasUsedPercent) {
                    Text(
                        text = "% used",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (groups.isEmpty()) {
                Text(
                    text = "No metered quotas reported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                groups.forEachIndexed { groupIndex, (groupName, groupMetrics) ->
                    if (groupIndex > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        )
                    }
                    val singleInline = groupMetrics.size == 1 && !groupMetrics[0].showProgressBar
                    if (singleInline) {
                        val metric = groupMetrics[0]
                        val title = buildString {
                            append(groupName)
                            if (metric.resetLabel.isNotBlank()) {
                                append(" · ")
                                append(metric.resetLabel)
                            }
                        }
                        val cd = "$groupName ${metric.label}: ${metric.valueLabel}" +
                            if (metric.resetLabel.isNotBlank()) ", ${metric.resetLabel}" else ""
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("${AgentsStudioTestTags.QUOTA_RING_PREFIX}${metric.id}")
                                .semantics(mergeDescendants = true) { contentDescription = cd },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = metric.valueLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (metric.isUnavailable) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                            )
                        }
                    } else {
                        val distinctResets = groupMetrics.mapNotNull { it.resetLabel.takeIf(String::isNotBlank) }.distinct()
                        val sharedReset = distinctResets.singleOrNull()
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = groupName,
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!sharedReset.isNullOrBlank()) {
                                    Text(
                                        text = "Resets $sharedReset",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                            groupMetrics.forEach { metric ->
                                QuotaMeterRow(
                                    groupName = groupName,
                                    metric = metric,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaMeterRow(
    groupName: String,
    metric: QuotaRingMetric,
) {
    val clamped = if (metric.progress.isFinite()) metric.progress.coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = HyloMotion.spatialDefault(),
        label = "hylo_quota_bar_${metric.id}",
    )
    val fillColor = if (metric.isWarning) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val valueText = if (metric.isUsedPercent) "${metric.valueLabel} used" else metric.valueLabel
    val cd = "$groupName ${metric.label}: $valueText" +
        if (metric.resetLabel.isNotBlank()) ", resets ${metric.resetLabel}" else ""

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${AgentsStudioTestTags.QUOTA_RING_PREFIX}${metric.id}")
            .semantics(mergeDescendants = true) { contentDescription = cd },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = metric.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(72.dp),
        )
        if (metric.showProgressBar) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                if (animatedProgress > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .clip(CircleShape)
                            .background(fillColor),
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        Text(
            text = metric.valueLabel,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFeatureSettings = "tnum",
            ),
            color = when {
                metric.isUnavailable -> MaterialTheme.colorScheme.onSurfaceVariant
                metric.isWarning -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 48.dp),
        )
    }
}

@Composable
internal fun NousGatewayAccountCard(
    account: NousGatewayAccountState,
    onStartSignIn: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onCancelSignIn: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    machineDisplayName: String = "this gateway",
) {
    var showDisconnectConfirm by rememberSaveable { mutableStateOf(false) }
    val cleanHostName = machineDisplayName.trim().ifBlank { "this gateway" }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(AgentsStudioTestTags.MODELS_NOUS_ACCOUNT_CARD),
        shape = HyloShapeTokens.LargeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = "Nous Portal",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (account.loggedIn) {
                            Text(
                                text = account.accountEmail
                                    ?: account.sourceLabel
                                    ?: "Authorized",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = cleanHostName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            val subtitle = if (!account.phoneAccountLabel.isNullOrBlank()) {
                                "Not authorized on $cleanHostName yet"
                            } else {
                                "Authorize $cleanHostName for Nous models & quotas"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                val plan = account.planName
                if (!plan.isNullOrBlank()) {
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = plan,
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (account.loggedIn && account.inheritedFromDefault) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CapabilityPill(label = "Inherited from default")
                }
            }

            if (!account.loggedIn &&
                !account.phoneAccountLabel.isNullOrBlank() &&
                account.activeSessionId == null &&
                !account.isStartingLogin
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AgentsStudioTestTags.MODELS_NOUS_PHONE_CONTEXT_BANNER),
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "Hylo is signed into Nous Portal (${account.phoneAccountLabel}) on this phone for Hermes Cloud. " +
                            "Self-hosted servers use a separate token grant so rotating refresh tokens don't conflict — tap below to approve $cleanHostName.",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!account.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Text(
                        text = account.errorMessage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            if (account.loggedIn && account.grantExpiring) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = buildString {
                                append("Portal grant expiring")
                                val exp = account.grantExpiresAt
                                if (!exp.isNullOrBlank()) {
                                    append(" (")
                                    append(exp)
                                    append(")")
                                }
                                append(". Re-sign in soon.")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onStartSignIn,
                            enabled = !account.isStartingLogin,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text("Re-sign in")
                        }
                    }
                }
            }

            val userCode = account.userCode
            if (account.activeSessionId != null && !userCode.isNullOrBlank()) {
                NousDeviceCodeCard(
                    userCode = userCode,
                    title = "Approve Gateway Nous Portal sign-in",
                    showLoadingIndicator = true,
                    loadingContentDescription = "Waiting for Nous Portal approval",
                    openBrowserEnabled = !account.launchUrl.isNullOrBlank(),
                    onOpenBrowser = {
                        val url = account.launchUrl
                        if (!url.isNullOrBlank()) {
                            onOpenBrowser(url)
                        }
                    },
                    onCancel = onCancelSignIn,
                    shape = HyloShapeTokens.Medium,
                    contentPadding = PaddingValues(14.dp),
                    titleStyle = MaterialTheme.typography.labelLargeEmphasized,
                    modifier = Modifier.testTag(AgentsStudioTestTags.MODELS_NOUS_DEVICE_CODE_CARD),
                )
            } else if (account.isStartingLogin || account.activeSessionId != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        contentDescription = "Starting Nous Portal sign-in",
                    )
                    Text(
                        text = "Waiting for Nous Portal authorization...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = onCancelSignIn,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Cancel")
                    }
                }
            } else if (account.loggedIn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val leftLabel = when {
                        !account.tokenPreview.isNullOrBlank() -> "Token ${account.tokenPreview}"
                        !account.disconnectable && !account.disconnectHint.isNullOrBlank() -> account.disconnectHint
                        else -> ""
                    }
                    if (leftLabel.isNotEmpty()) {
                        Text(
                            text = leftLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    if (account.disconnectable) {
                        TextButton(
                            onClick = { showDisconnectConfirm = true },
                            enabled = !account.isDisconnecting,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(AgentsStudioTestTags.MODELS_NOUS_DISCONNECT_BUTTON),
                        ) {
                            Text(
                                text = if (account.isDisconnecting) "Disconnecting..." else "Disconnect",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }
                    }
                }
                if (!account.disconnectable &&
                    !account.tokenPreview.isNullOrBlank() &&
                    !account.disconnectHint.isNullOrBlank()
                ) {
                    Text(
                        text = account.disconnectHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onStartSignIn,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.MODELS_NOUS_SIGN_IN_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (!account.phoneAccountLabel.isNullOrBlank()) {
                            "Authorize $cleanHostName"
                        } else {
                            "Sign in on $cleanHostName"
                        },
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = {
                Text(
                    text = "Disconnect Nous Portal?",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = "Remove Nous Portal authorization from $cleanHostName? " +
                        "Your phone's Nous Portal sign-in for Hermes Cloud will stay intact.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        onDisconnect()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.MODELS_NOUS_DISCONNECT_CONFIRM_BUTTON),
                ) {
                    Text("Disconnect", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDisconnectConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}
