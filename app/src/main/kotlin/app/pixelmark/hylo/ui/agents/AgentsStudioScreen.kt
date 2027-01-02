@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.agents

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.ui.chat.AgentLivingBoardDrawer
import app.pixelmark.hylo.ui.chat.HeroLivingBoardConfig
import app.pixelmark.hylo.ui.chat.PinnedBoardHostDeps
import app.pixelmark.hylo.ui.common.HubNoticeBanner

@Composable
fun AgentsStudioScreen(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    onOpenBotChat: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    onLaunchExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    linkPreviewsEnabled: Boolean = true,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    dismissKeyboardOnSend: Boolean = true,
    showRoomActivityEmoji: Boolean = true,
    pinnedBoardDeps: PinnedBoardHostDeps? = null,
    onSendPinnedBoardPrompt: (AgentProfileEntity, String) -> Unit = { _, _ -> },
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
) {
    val haptics = rememberHyloHaptics()
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(AgentsStudioTestTags.STUDIO_ROOT),
    ) {
        // Hide the 4-pillar tab bar when inside an active full-bleed Group Room conversation.
        val insideActiveRoom = uiState.selectedTab == AgentsStudioTab.ROOMS && uiState.activeRoom != null
        if (!insideActiveRoom) {
            HyloConnectedButtonGroup(
                items = AgentsStudioTab.entries,
                selectedItem = uiState.selectedTab,
                onSelect = viewModel::selectTab,
                labelProvider = { it.label },
                itemTestTag = { "${AgentsStudioTestTags.TAB_PREFIX}${it.name}" },
                accessibilityRole = Role.Tab,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        uiState.notice?.let { notice ->
            HubNoticeBanner(
                notice = notice,
                onDismiss = viewModel::dismissNotice,
                onReconnect = onReconnect,
                onSignInAgain = onSignInAgain,
                dismissContentDescription = "Dismiss notice",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        when (uiState.selectedTab) {
            AgentsStudioTab.AGENTS -> {
                val heroProfile = uiState.activeProfile
                val heroLivingBoard = if (pinnedBoardDeps != null && heroProfile != null) {
                    HeroLivingBoardConfig(
                        deps = pinnedBoardDeps,
                        target = uiState.pinnedBoardTarget,
                        isRefreshing = uiState.isPinnedBoardRefreshing,
                        expandRequestToken = if (uiState.livingBoardExpandProfile == heroProfile.profileName) {
                            uiState.livingBoardExpandToken
                        } else {
                            0
                        },
                        onRefresh = { viewModel.refreshPinnedBoard(heroProfile) },
                        onUnpin = { viewModel.unpinProfileBoard(heroProfile) },
                        onSendPrompt = { prompt -> onSendPinnedBoardPrompt(heroProfile, prompt) },
                        onBoardLoaded = { viewModel.onPinnedBoardLoaded(heroProfile) },
                    )
                } else {
                    null
                }
                AgentsProfilesPane(
                    heroLivingBoard = heroLivingBoard,
                    uiState = uiState,
                    onRefresh = viewModel::refreshProfiles,
                    onSelectActive = viewModel::setActiveAgent,
                    onCreateAgent = viewModel::createAgent,
                    onRenameAgent = viewModel::renameAgent,
                    onDeleteAgent = viewModel::deleteAgent,
                    onUpdateDescription = viewModel::updateAgentDescription,
                    onUpdateModel = viewModel::updateAgentDefaultModel,
                    onUpdateIdentity = viewModel::updateAgentIdentity,
                    onOpenSoulEditor = viewModel::openSoulEditor,
                    onSoulContentChange = viewModel::onSoulContentChanged,
                    onSaveSoul = viewModel::saveSoulEditor,
                    onDismissSoul = viewModel::dismissSoulEditor,
                    onOpenGuardrails = viewModel::openGuardrails,
                    onRefreshGuardrails = viewModel::refreshGuardrails,
                    onToggleApprovalRule = viewModel::toggleApprovalRule,
                    onDeleteApprovalRule = viewModel::deleteApprovalRule,
                    onGuardrailsCompileInputChange = viewModel::onGuardrailsCompileInputChanged,
                    onCompilePlainEnglishRules = viewModel::compilePlainEnglishRules,
                    onSaveCompiledRule = viewModel::saveCompiledRule,
                    onDismissCompiledRule = viewModel::dismissCompiledRule,
                    onSimulateApprovalRule = viewModel::simulateApprovalRule,
                    onDismissGuardrails = viewModel::dismissGuardrails,
                    onExportAgent = viewModel::exportAgent,
                    onImportAgent = viewModel::importAgent,
                    onEnsureModelsLoaded = {
                        if (uiState.modelProviders.isEmpty() && !uiState.isLoadingModels) {
                            viewModel.refreshModelRouting(forceModelRefresh = false)
                        }
                    },
                    onOpenBotChat = { profile ->
                        viewModel.openCanonicalBotChat(profile, onOpenBotChat)
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            AgentsStudioTab.ROOMS -> {
                GroupRoomsStage(
                    uiState = uiState,
                    viewModel = viewModel,
                    linkPreviewsEnabled = linkPreviewsEnabled,
                    chatStyle = chatStyle,
                    dismissKeyboardOnSend = dismissKeyboardOnSend,
                    showRoomActivityEmoji = showRoomActivityEmoji,
                    modifier = Modifier.weight(1f),
                )
            }

            AgentsStudioTab.MODELS -> {
                ModelRoutingStudioPane(
                    uiState = uiState,
                    viewModel = viewModel,
                    modifier = Modifier.weight(1f),
                    onLaunchExternalUrl = onLaunchExternalUrl,
                )
            }

            AgentsStudioTab.CAPABILITIES -> {
                CapabilitiesStudioPane(
                    uiState = uiState,
                    viewModel = viewModel,
                    onLaunchExternalUrl = onLaunchExternalUrl,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AgentsProfilesPane(
    uiState: AgentsStudioUiState,
    onRefresh: () -> Unit,
    onSelectActive: (String) -> Unit,
    onCreateAgent: (name: String, description: String, soul: String, cloneFrom: String?, provider: String?, model: String?) -> Unit,
    onRenameAgent: (String, String) -> Unit,
    onDeleteAgent: (String) -> Unit,
    onUpdateDescription: (String, String) -> Unit,
    onUpdateModel: (String, String, String) -> Unit,
    onUpdateIdentity: (String, Int, AgentShapeId) -> Unit,
    onOpenSoulEditor: (AgentProfileEntity) -> Unit,
    onSoulContentChange: (String) -> Unit,
    onSaveSoul: () -> Unit,
    onDismissSoul: () -> Unit,
    onOpenGuardrails: (AgentProfileEntity) -> Unit,
    onRefreshGuardrails: () -> Unit,
    onToggleApprovalRule: (ApprovalRuleItem) -> Unit,
    onDeleteApprovalRule: (ApprovalRuleItem) -> Unit,
    onGuardrailsCompileInputChange: (String) -> Unit,
    onCompilePlainEnglishRules: () -> Unit,
    onSaveCompiledRule: (Int) -> Unit,
    onDismissCompiledRule: (Int) -> Unit,
    onSimulateApprovalRule: (kind: String, target: String, access: String?, context: String) -> Unit,
    onDismissGuardrails: () -> Unit,
    onExportAgent: (String) -> Unit,
    onImportAgent: (String, String?) -> Unit,
    onEnsureModelsLoaded: () -> Unit,
    onOpenBotChat: (AgentProfileEntity) -> Unit,
    heroLivingBoard: HeroLivingBoardConfig? = null,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var identityEditProfileName by rememberSaveable { mutableStateOf<String?>(null) }
    var renameProfileName by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteProfileName by rememberSaveable { mutableStateOf<String?>(null) }
    var detailEditProfileName by rememberSaveable { mutableStateOf<String?>(null) }
    val identityEditTarget = identityEditProfileName?.let { name ->
        uiState.profiles.firstOrNull { it.profileName == name }
    }
    val renameTarget = renameProfileName?.let { name ->
        uiState.profiles.firstOrNull { it.profileName == name }
    }
    val deleteTarget = deleteProfileName?.let { name ->
        uiState.profiles.firstOrNull { it.profileName == name }
    }
    val detailEditTarget = detailEditProfileName?.let { name ->
        uiState.profiles.firstOrNull { it.profileName == name }
    }

    val activeProfile = uiState.activeProfile

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (activeProfile != null) {
            item(key = "active_agent_hero") {
                ActiveAgentHeroCard(
                    profile = activeProfile,
                    hasBotChat = uiState.canonicalSessionsByProfile.containsKey(activeProfile.profileName),
                    isBusy = uiState.isMutatingProfile,
                    onOpenSoul = { onOpenSoulEditor(activeProfile) },
                    onOpenGuardrails = { onOpenGuardrails(activeProfile) },
                    onCustomizeIdentity = { identityEditProfileName = activeProfile.profileName },
                    onOpenBotChat = { onOpenBotChat(activeProfile) },
                    onExport = { onExportAgent(activeProfile.profileName) },
                    onEditDetails = { detailEditProfileName = activeProfile.profileName },
                    onRename = { renameProfileName = activeProfile.profileName },
                    onDelete = if (activeProfile.profileName != MachineEntity.DEFAULT_PROFILE_NAME) {
                        { deleteProfileName = activeProfile.profileName }
                    } else {
                        null
                    },
                    livingBoard = heroLivingBoard,
                )
            }
        }

        item(key = "agents_actions_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_CREATE_BUTTON),
                    shape = HyloShapeTokens.Full,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New agent", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                OutlinedButton(
                    onClick = { showImportDialog = true },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_IMPORT_BUTTON),
                    shape = HyloShapeTokens.Full,
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    if (uiState.isLoadingProfiles) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp), contentDescription = "Refreshing agents")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh agents",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        val otherProfiles = if (activeProfile != null) {
            uiState.profiles.filterNot { it.profileName == activeProfile.profileName }
        } else {
            uiState.profiles
        }

        if (otherProfiles.isNotEmpty()) {
            item(key = "agents_roster_header") {
                Text(
                    text = if (activeProfile != null) {
                        "Other profiles (${otherProfiles.size})"
                    } else {
                        "Profiles (${otherProfiles.size})"
                    },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            itemsIndexed(
                items = otherProfiles,
                key = { _, profile -> profile.profileName },
            ) { index, profile ->
                val isActive = profile.profileName == uiState.activeProfileName
                val shapeId = AgentShapeId.fromIdOrDefault(profile.shapeId)
                val seedColor = Color(profile.seedColorArgb)
                val resolvedName = profile.displayLabel()

                SegmentedListItem(
                    selected = isActive,
                    onClick = { onSelectActive(profile.profileName) },
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = otherProfiles.size),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTrailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedSupportingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${AgentsStudioTestTags.AGENT_ROW_PREFIX}${profile.profileName}"),
                    leadingContent = {
                        AgentPolygonAvatar(
                            shapeId = shapeId,
                            contentDescription = null,
                            monogram = resolvedName.take(1).uppercase(),
                            active = isActive,
                            visualSize = 44.dp,
                            containerColor = seedColor.copy(alpha = 0.22f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "@${profile.profileName} · ${profile.modelName.ifBlank { "default model" }}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (profile.description.isNotBlank()) {
                            Text(
                                text = profile.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val cardButtonBorder = BorderStroke(
                            width = 1.dp,
                            color = if (isActive) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        )
                        val cardButtonContentColor = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onOpenSoulEditor(profile) },
                                shape = HyloShapeTokens.Full,
                                border = cardButtonBorder,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = cardButtonContentColor,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text("Instructions", style = MaterialTheme.typography.labelMediumEmphasized)
                            }
                            OutlinedButton(
                                onClick = { onOpenBotChat(profile) },
                                shape = HyloShapeTokens.Full,
                                border = cardButtonBorder,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = cardButtonContentColor,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text("Bot Chat", style = MaterialTheme.typography.labelMediumEmphasized)
                            }
                            var profileActionsExpanded by rememberSaveable(profile.profileName) { mutableStateOf(false) }
                            Box {
                                IconButton(
                                    onClick = { profileActionsExpanded = true },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "More actions for $resolvedName",
                                            tint = cardButtonContentColor,
                                        )
                                }
                                HyloSegmentedDropdownMenu(
                                    expanded = profileActionsExpanded,
                                    onDismissRequest = { profileActionsExpanded = false },
                                ) {
                                    HyloSegmentedMenuItem(
                                        text = "Guardrails",
                                        onClick = {
                                            profileActionsExpanded = false
                                            onOpenGuardrails(profile)
                                        },
                                    )
                                    HyloSegmentedMenuItem(
                                        text = "Style",
                                        onClick = {
                                            profileActionsExpanded = false
                                            identityEditProfileName = profile.profileName
                                        },
                                    )
                                    HyloSegmentedMenuItem(
                                        text = "Rename",
                                        modifier = Modifier.testTag(
                                            if (isActive) AgentsStudioTestTags.AGENT_RENAME_BUTTON else "rename_${profile.profileName}",
                                        ),
                                        onClick = {
                                            profileActionsExpanded = false
                                            renameProfileName = profile.profileName
                                        },
                                    )
                                    if (profile.profileName != MachineEntity.DEFAULT_PROFILE_NAME) {
                                        HyloSegmentedMenuItem(
                                            text = "Delete",
                                            isDestructive = true,
                                            modifier = Modifier.testTag("delete_${profile.profileName}"),
                                            onClick = {
                                                profileActionsExpanded = false
                                                deleteProfileName = profile.profileName
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                trailingContent = {
                    if (isActive) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Active agent",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                content = {
                    Text(
                        text = resolvedName,
                        style = if (isActive) {
                            MaterialTheme.typography.titleMediumEmphasized
                        } else {
                            MaterialTheme.typography.titleMedium
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            }
        }
    }

    if (showCreateDialog) {
        CreateAgentDialog(
            existingProfiles = uiState.profiles,
            onConfirm = { name, desc, soul, cloneFrom, provider, model ->
                showCreateDialog = false
                onCreateAgent(name, desc, soul, cloneFrom, provider, model)
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    if (showImportDialog) {
        ImportAgentDialog(
            onConfirm = { archivePath, targetName ->
                showImportDialog = false
                onImportAgent(archivePath, targetName)
            },
            onDismiss = { showImportDialog = false },
        )
    }

    val soulState = uiState.soulEditor
    if (soulState != null) {
        SoulEditorSheet(
            state = soulState,
            onContentChange = onSoulContentChange,
            onSave = onSaveSoul,
            onDismiss = onDismissSoul,
        )
    }

    val guardrailsState = uiState.guardrailsEditor
    if (guardrailsState != null) {
        ApprovalRulesSheet(
            state = guardrailsState,
            onRefresh = onRefreshGuardrails,
            onToggleRule = onToggleApprovalRule,
            onDeleteRule = onDeleteApprovalRule,
            onCompileInputChanged = onGuardrailsCompileInputChange,
            onCompileRules = onCompilePlainEnglishRules,
            onSaveCompiledRule = onSaveCompiledRule,
            onDismissCompiledRule = onDismissCompiledRule,
            onSimulateRule = onSimulateApprovalRule,
            onDismiss = onDismissGuardrails,
        )
    }

    val idTarget = identityEditTarget
    if (idTarget != null) {
        AgentIdentityPickerSheet(
            profile = idTarget,
            onSave = { seedArgb, shapeId ->
                identityEditProfileName = null
                onUpdateIdentity(idTarget.profileName, seedArgb, shapeId)
            },
            onDismiss = { identityEditProfileName = null },
        )
    }

    val rnTarget = renameTarget
    if (rnTarget != null) {
        RenameAgentDialog(
            profile = rnTarget,
            onConfirm = { newName ->
                renameProfileName = null
                onRenameAgent(rnTarget.profileName, newName)
            },
            onDismiss = { renameProfileName = null },
        )
    }

    val delTarget = deleteTarget
    if (delTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteProfileName = null },
            title = { Text("Delete @${delTarget.profileName}?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    "This removes the agent profile and its local configuration on the host. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteProfileName = null
                        onDeleteAgent(delTarget.profileName)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag(AgentsStudioTestTags.AGENT_DELETE_BUTTON),
                ) {
                    Text("Delete", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteProfileName = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    val editDetails = detailEditTarget
    if (editDetails != null) {
        EditAgentDetailsDialog(
            profile = editDetails,
            modelProviders = uiState.modelProviders,
            isLoadingModels = uiState.isLoadingModels,
            onRequestModels = onEnsureModelsLoaded,
            onSave = { desc, provider, model ->
                detailEditProfileName = null
                if (desc != editDetails.description) {
                    onUpdateDescription(editDetails.profileName, desc)
                }
                if (provider.isNotBlank() && model.isNotBlank() &&
                    (provider != editDetails.providerName || model != editDetails.modelName)
                ) {
                    onUpdateModel(editDetails.profileName, provider, model)
                }
            },
            onDismiss = { detailEditProfileName = null },
        )
    }
}

@Composable
private fun ActiveAgentHeroCard(
    profile: AgentProfileEntity,
    hasBotChat: Boolean,
    isBusy: Boolean,
    onOpenSoul: () -> Unit,
    onOpenGuardrails: () -> Unit,
    onCustomizeIdentity: () -> Unit,
    onOpenBotChat: () -> Unit,
    onExport: () -> Unit,
    onEditDetails: () -> Unit,
    onRename: () -> Unit,
    onDelete: (() -> Unit)? = null,
    livingBoard: HeroLivingBoardConfig? = null,
) {
    var heroMenuExpanded by rememberSaveable(profile.profileName) { mutableStateOf(false) }
    val resolvedName = profile.displayLabel()
    val heroPadding = if (LocalConfiguration.current.screenWidthDp < 360) 16.dp else 20.dp
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(AgentsStudioTestTags.AGENT_HERO_CARD),
        shape = HyloShapeTokens.ExtraLargeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(heroPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val heroBg = if (profile.seedColorArgb != 0) Color(profile.seedColorArgb) else MaterialTheme.colorScheme.primary
                val heroFg = if (profile.seedColorArgb != 0) {
                    if (heroBg.luminance() > 0.35f) Color.Black else Color.White
                } else {
                    MaterialTheme.colorScheme.onPrimary
                }
                AgentPolygonAvatar(
                    shapeId = AgentShapeId.fromIdOrDefault(profile.shapeId),
                    contentDescription = "$resolvedName avatar",
                    monogram = resolvedName.take(1).uppercase(),
                    active = true,
                    visualSize = 64.dp,
                    containerColor = heroBg,
                    contentColor = heroFg,
                    onClick = onCustomizeIdentity,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = resolvedName,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "@${profile.profileName} · ${profile.modelName.ifBlank { "default" }}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.description.isNotBlank()) {
                        Text(
                            text = profile.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEditDetails,
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit agent details")
                    }
                    Box {
                        IconButton(
                            onClick = { heroMenuExpanded = true },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More actions for $resolvedName",
                            )
                        }
                        HyloSegmentedDropdownMenu(
                            expanded = heroMenuExpanded,
                            onDismissRequest = { heroMenuExpanded = false },
                        ) {
                            HyloSegmentedMenuItem(
                                text = "Rename",
                                modifier = Modifier.testTag(AgentsStudioTestTags.AGENT_RENAME_BUTTON),
                                onClick = {
                                    heroMenuExpanded = false
                                    onRename()
                                },
                            )
                            if (onDelete != null) {
                                HyloSegmentedMenuItem(
                                    text = "Delete",
                                    isDestructive = true,
                                    modifier = Modifier.testTag("delete_${profile.profileName}"),
                                    onClick = {
                                        heroMenuExpanded = false
                                        onDelete()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            val heroSecondaryBorder = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.35f),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onOpenBotChat,
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_BOT_CHAT_BUTTON),
                ) {
                    Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (hasBotChat) "Open Bot Chat" else "Bot Chat",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }

                FilledTonalButton(
                    onClick = onOpenSoul,
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    border = heroSecondaryBorder,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_SOUL_BUTTON),
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Instructions", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                FilledTonalButton(
                    onClick = onOpenGuardrails,
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    border = heroSecondaryBorder,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_GUARDRAILS_BUTTON),
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Guardrails", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                FilledTonalButton(
                    onClick = onCustomizeIdentity,
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    border = heroSecondaryBorder,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_IDENTITY_BUTTON),
                ) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Identity", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                OutlinedButton(
                    onClick = onExport,
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    border = heroSecondaryBorder,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_EXPORT_BUTTON),
                ) {
                    Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
            if (livingBoard != null) {
                AgentLivingBoardDrawer(
                    profileName = profile.profileName,
                    pinnedBoardId = profile.pinnedBoardId?.takeIf { it.isNotBlank() },
                    target = livingBoard.target,
                    deps = livingBoard.deps,
                    isRefreshing = livingBoard.isRefreshing,
                    expandRequestToken = livingBoard.expandRequestToken,
                    onRefresh = livingBoard.onRefresh,
                    onUnpin = livingBoard.onUnpin,
                    onSendPrompt = livingBoard.onSendPrompt,
                    onBoardLoaded = livingBoard.onBoardLoaded,
                )
            }
        }
    }
}

@Composable
private fun SoulEditorSheet(
    state: SoulEditorState,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val initialContent = remember(state.profileName, state.isLoading) { state.content }
    var showDiscardConfirm by remember(state.profileName) { mutableStateOf(false) }
    val isDirty = !state.isLoading && state.content != initialContent
    val requestDismiss = {
        if (isDirty) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }
    HyloBottomSheet(
        onDismissRequest = requestDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Sticky header row so Save/Cancel stay reachable above the soft keyboard
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = requestDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
                Text(
                    text = "SOUL.md",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onSave()
                    },
                    enabled = !state.isLoading && !state.isSaving,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_SOUL_SAVE_BUTTON),
                ) {
                    Text(
                        text = if (state.isSaving) "Saving..." else "Save SOUL.md",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Discard unsaved edits?",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showDiscardConfirm = false }) { Text("Keep editing") }
                        TextButton(onClick = onDismiss) { Text("Discard") }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "@${state.profileName} · ${state.displayName.ifBlank { state.profileName }} system persona & operating instructions",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(contentDescription = "Loading SOUL.md")
                    }
                } else {
                    OutlinedTextField(
                        value = state.content,
                        onValueChange = {
                            showDiscardConfirm = false
                            onContentChange(it)
                        },
                        minLines = 8,
                        maxLines = 18,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(AgentsStudioTestTags.AGENT_SOUL_EDITOR_INPUT),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                        placeholder = { Text("Write persona instructions for this agent...") },
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentIdentityPickerSheet(
    profile: AgentProfileEntity,
    onSave: (seedColorArgb: Int, shapeId: AgentShapeId) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedShape by rememberSaveable(profile.profileName) {
        mutableStateOf(AgentShapeId.fromIdOrDefault(profile.shapeId))
    }
    var selectedSeed by rememberSaveable(profile.profileName) {
        mutableIntStateOf(profile.seedColorArgb)
    }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Agent Identity",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
            )

            val previewBg = Color(selectedSeed)
            val previewFg = if (previewBg.luminance() > 0.35f) Color.Black else Color.White
            AgentPolygonAvatar(
                shapeId = selectedShape,
                contentDescription = "Preview badge",
                monogram = profile.displayLabel().take(1).uppercase(),
                active = true,
                visualSize = 76.dp,
                containerColor = previewBg,
                contentColor = previewFg,
            )

            Text(
                text = "HCT Seed Pigment",
                style = MaterialTheme.typography.titleSmallEmphasized,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val seedNames = listOf(
                    "Iris Relay",
                    "Copper Spark",
                    "Ochre Signal",
                    "Moss Studio",
                    "Jade Canopy",
                    "Petrol Teal",
                    "Plum Editorial",
                    "Slate Daemon",
                )
                HyloColorTokens.CuratedAgentSeeds.forEachIndexed { idx, seedColor ->
                    val argb = seedColor.toArgb()
                    val isSelected = selectedSeed == argb
                    val seedLabel = seedNames.getOrElse(idx) { "Seed ${idx + 1}" }
                    val checkTint = if (seedColor.luminance() > 0.35f) Color.Black else Color.White
                    Box(
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                haptics(HyloHapticEvent.TICK)
                                selectedSeed = argb
                            }
                            .semantics {
                                contentDescription = seedLabel
                                selected = isSelected
                            }
                            .testTag("${AgentsStudioTestTags.AGENT_SEED_OPTION_PREFIX}$idx"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier.size(38.dp),
                            shape = CircleShape,
                            color = seedColor,
                            border = if (isSelected) {
                                BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface)
                            } else {
                                null
                            },
                        ) {
                            if (isSelected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = checkTint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "MaterialShapes Stamp",
                style = MaterialTheme.typography.titleSmallEmphasized,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AgentShapeId.entries.forEach { shape ->
                    val isSelected = selectedShape == shape
                    val selectedFg = if (Color(selectedSeed).luminance() > 0.35f) Color.Black else Color.White
                    AgentPolygonAvatar(
                        shapeId = shape,
                        contentDescription = shape.name,
                        monogram = if (isSelected) "✓" else profile.displayLabel().take(1).uppercase(),
                        active = isSelected,
                        visualSize = 44.dp,
                        containerColor = if (isSelected) {
                            Color(selectedSeed)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (isSelected) selectedFg else MaterialTheme.colorScheme.onSurface,
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            selectedShape = shape
                        },
                        modifier = Modifier
                            .semantics { selected = isSelected }
                            .testTag("${AgentsStudioTestTags.AGENT_SHAPE_OPTION_PREFIX}${shape.name}"),
                    )
                }
            }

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
                        onSave(selectedSeed, selectedShape)
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Apply identity", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

@Composable
private fun CreateAgentDialog(
    existingProfiles: List<AgentProfileEntity>,
    onConfirm: (name: String, description: String, soul: String, cloneFrom: String?, provider: String?, model: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var soul by rememberSaveable { mutableStateOf("") }
    var cloneFrom by rememberSaveable { mutableStateOf<String?>(null) }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Create Agent Profile",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Profile slug") },
                placeholder = { Text("e.g. researcher") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AgentsStudioTestTags.AGENT_CREATE_NAME_INPUT),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = soul,
                onValueChange = { soul = it },
                label = { Text("Initial SOUL.md (optional)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            if (existingProfiles.isNotEmpty()) {
                Text("Clone config from (optional)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = cloneFrom == null,
                        onClick = { cloneFrom = null },
                        label = { Text("Blank") },
                    )
                    existingProfiles.take(4).forEach { existing ->
                        FilterChip(
                            selected = cloneFrom == existing.profileName,
                            onClick = { cloneFrom = existing.profileName },
                            label = { Text("@${existing.profileName}") },
                        )
                    }
                }
            }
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
                        onConfirm(name, description, soul, cloneFrom, null, null)
                    },
                    enabled = name.trim().isNotEmpty(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.AGENT_CREATE_CONFIRM_BUTTON),
                ) {
                    Text("Create", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

@Composable
private fun RenameAgentDialog(
    profile: AgentProfileEntity,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable(profile.profileName) { mutableStateOf(profile.displayName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename @${profile.profileName}", style = MaterialTheme.typography.titleLargeEmphasized) },
        text = {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text(if (profile.profileName == MachineEntity.DEFAULT_PROFILE_NAME) "Display name" else "New profile name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(newName) },
                enabled = newName.trim().isNotEmpty(),
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EditAgentDetailsDialog(
    profile: AgentProfileEntity,
    modelProviders: List<ModelOptionProvider>,
    isLoadingModels: Boolean,
    onRequestModels: () -> Unit,
    onSave: (description: String, provider: String, model: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var description by rememberSaveable(profile.profileName) { mutableStateOf(profile.description) }
    var provider by rememberSaveable(profile.profileName) { mutableStateOf(profile.providerName) }
    var model by rememberSaveable(profile.profileName) { mutableStateOf(profile.modelName) }
    var showModelPicker by rememberSaveable(profile.profileName) { mutableStateOf(false) }

    val modelDisplay = formatModelSlotDisplay(provider, model)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit @${profile.profileName}", style = MaterialTheme.typography.titleLargeEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Default model",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(AgentsStudioTestTags.AGENT_EDIT_MODEL_PICKER),
                        shape = HyloShapeTokens.Medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        onClick = {
                            if (modelProviders.isEmpty()) {
                                onRequestModels()
                            }
                            showModelPicker = true
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = modelDisplay.ifBlank { "Select default model" },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = if (modelDisplay.isNotBlank()) {
                                        HyloMonoFontFamily
                                    } else {
                                        MaterialTheme.typography.bodySmall.fontFamily
                                    },
                                ),
                                color = if (modelDisplay.isNotBlank()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Change",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(description, provider, model) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )

    if (showModelPicker) {
        RoutingModelPickerSheet(
            title = "Default Model · @${profile.profileName}",
            providers = modelProviders,
            isLoading = isLoadingModels,
            onSelect = { selectedProvider, selectedModel ->
                provider = selectedProvider
                model = selectedModel
                showModelPicker = false
            },
            onDismiss = { showModelPicker = false },
        )
    }
}

@Composable
private fun ImportAgentDialog(
    onConfirm: (archivePath: String, targetName: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var archivePath by rememberSaveable { mutableStateOf("") }
    var targetName by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import profile archive", style = MaterialTheme.typography.titleLargeEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = archivePath,
                    onValueChange = { archivePath = it },
                    label = { Text("Server archive path (.tar.gz)") },
                    placeholder = { Text("/path/to/agent.tar.gz") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Enter the path to an archive stored on the connected host server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = targetName,
                    onValueChange = { targetName = it },
                    label = { Text("Profile name override (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(archivePath, targetName.trim().takeIf { it.isNotEmpty() }) },
                enabled = archivePath.trim().isNotEmpty(),
            ) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
