@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.agents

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloMultiBrowseCarousel
import app.pixelmark.hylo.core.designsystem.component.HyloRichSegmentedCard
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSplitSwitchDivider
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.AgentPluginHubItem
import app.pixelmark.hylo.core.protocol.InstalledSkillItem
import app.pixelmark.hylo.core.protocol.SkillHubMeta
import app.pixelmark.hylo.core.protocol.ToolsetSummaryItem

@Composable
fun CapabilitiesStudioPane(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    onLaunchExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        HyloConnectedButtonGroup(
            items = CapabilitiesSubTab.entries,
            selectedItem = uiState.selectedCapabilitiesSubTab,
            onSelect = viewModel::selectCapabilitiesSubTab,
            labelProvider = { subTab -> subTab.label },
            itemTestTag = { "${AgentsStudioTestTags.CAP_SUBTAB_PREFIX}${it.name}" },
            accessibilityRole = Role.Tab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )

        when (uiState.selectedCapabilitiesSubTab) {
            CapabilitiesSubTab.SKILLS -> SkillsHubSubPane(
                uiState = uiState,
                viewModel = viewModel,
                modifier = Modifier.weight(1f),
            )

            CapabilitiesSubTab.TOOLSETS -> ToolsetsSubPane(
                uiState = uiState,
                viewModel = viewModel,
                modifier = Modifier.weight(1f),
            )

            CapabilitiesSubTab.PLUGINS -> PluginsSubPane(
                uiState = uiState,
                viewModel = viewModel,
                modifier = Modifier.weight(1f),
            )

            CapabilitiesSubTab.MCP -> McpSubPane(
                uiState = uiState,
                viewModel = viewModel,
                onLaunchExternalUrl = onLaunchExternalUrl,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ── Skills Hub ───────────────────────────────────────────────────────────────────────────────────

@Composable
private fun SkillsHubSubPane(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    modifier: Modifier = Modifier,
) {
    var pendingUninstallSkillName by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingUninstallSkill = pendingUninstallSkillName?.let { name ->
        uiState.installedSkills.firstOrNull { it.name == name }
    }
    var localStatusFilterName by rememberSaveable { mutableStateOf(SkillLocalFilter.ALL.name) }
    val localStatusFilter = SkillLocalFilter.entries.firstOrNull { it.name == localStatusFilterName }
        ?: SkillLocalFilter.ALL
    val filteredInstalledSkills = remember(uiState.installedSkills, uiState.skillHubSearchQuery, localStatusFilter) {
        filterInstalledSkills(
            skills = uiState.installedSkills,
            query = uiState.skillHubSearchQuery,
            filter = localStatusFilter,
        )
    }
    val isLocallyFiltered = uiState.skillHubSearchQuery.isNotBlank() || localStatusFilter != SkillLocalFilter.ALL

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 10.dp,
            bottom = 10.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!uiState.activeBackgroundActionLabel.isNullOrBlank()) {
            item(key = "skills_bg_action") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp), contentDescription = "Running skill action")
                        Text(
                            text = uiState.activeBackgroundActionLabel,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
        }

        // Featured Official Skills in M3E HorizontalMultiBrowseCarousel
        if (uiState.featuredHubSkills.isNotEmpty()) {
            item(key = "skills_carousel_header") {
                Text(
                    text = "Skills Hub · Featured",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item(key = "skills_carousel") {
                HyloMultiBrowseCarousel(
                    items = uiState.featuredHubSkills,
                    preferredItemWidth = 240.dp,
                    modifier = Modifier.testTag(AgentsStudioTestTags.SKILLS_CAROUSEL),
                ) { skill, shape ->
                    FeaturedSkillCarouselCard(
                        skill = skill,
                        onInstall = {
                            viewModel.installHubSkill(skill.identifier.ifBlank { skill.name })
                        },
                    )
                }
            }
        }

        // Hub Search + New Skill + Updates
        item(key = "skills_search_and_actions") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = uiState.skillHubSearchQuery,
                        onValueChange = viewModel::onSkillHubSearchQueryChanged,
                        placeholder = { Text("Filter installed or search Hub...") },
                        singleLine = true,
                        shape = HyloShapeTokens.Full,
                        trailingIcon = {
                            if (uiState.skillHubSearchQuery.isNotBlank()) {
                                IconButton(
                                    onClick = { viewModel.onSkillHubSearchQueryChanged("") },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { viewModel.executeSkillHubSearch() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(AgentsStudioTestTags.SKILLS_SEARCH_INPUT),
                    )
                    FilledTonalIconButton(
                        onClick = viewModel::executeSkillHubSearch,
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        if (uiState.isSearchingSkillHub) {
                            HyloLoadingIndicator(modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = "Search hub")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(
                        onClick = viewModel::openNewSkillEditor,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "New skill",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (uiState.availableSkillUpdates.isNotEmpty()) {
                        Button(
                            onClick = viewModel::updateAllHubSkills,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Update (${uiState.availableSkillUpdates.size})",
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    FilledTonalIconButton(
                        onClick = viewModel::refreshSkills,
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        if (uiState.isLoadingSkills) {
                            HyloLoadingIndicator(modifier = Modifier.size(20.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh skills",
                            )
                        }
                    }
                }
            }
        }

        // Hub Search Results
        if (uiState.skillHubSearchResults.isNotEmpty()) {
            item(key = "skills_search_results_header") {
                Text(
                    text = "Hub Search Results (${uiState.skillHubSearchResults.size})",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            itemsIndexed(
                items = uiState.skillHubSearchResults,
                key = { idx, item -> "hub_${item.identifier}_${item.name}#$idx" },
            ) { _, item ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmallEmphasized)
                            if (item.description.isNotBlank()) {
                                Text(
                                    item.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                "${item.source} · ${item.trustLevel.ifBlank { "community" }}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        FilledTonalButton(
                            onClick = { viewModel.installHubSkill(item.identifier.ifBlank { item.name }) },
                            enabled = !item.installed,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (item.installed) "Installed" else "Install")
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }

        // Installed Skills
        item(key = "installed_skills_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (isLocallyFiltered) {
                        "Installed Skills (${filteredInstalledSkills.size} of ${uiState.installedSkills.size})"
                    } else {
                        "Installed Skills (${uiState.installedSkills.size})"
                    },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (uiState.installedSkills.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SkillLocalFilter.entries.forEach { filterOption ->
                            FilterChip(
                                selected = localStatusFilter == filterOption,
                                onClick = { localStatusFilterName = filterOption.name },
                                label = { Text(filterOption.label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                }
            }
        }

        if (filteredInstalledSkills.isEmpty() && uiState.installedSkills.isNotEmpty()) {
            item(key = "installed_skills_empty_filter") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "No installed skills match your filter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(
                        onClick = {
                            localStatusFilterName = SkillLocalFilter.ALL.name
                            viewModel.onSkillHubSearchQueryChanged("")
                        },
                    ) {
                        Text("Clear filters")
                    }
                }
            }
        } else {
            itemsIndexed(
                items = filteredInstalledSkills,
                key = { _, skill -> "installed_${skill.name}" },
            ) { _, skill ->
                InstalledSkillRow(
                    skill = skill,
                    onToggleEnabled = { viewModel.toggleSkill(skill.name, it) },
                    onToggleLocked = { viewModel.lockSkill(skill.name, !skill.locked) },
                    onEditSkill = { viewModel.openSkillEditor(skill.name) },
                    onUninstall = { pendingUninstallSkillName = skill.name },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }

    val skillToRemove = pendingUninstallSkill
    if (skillToRemove != null) {
        AlertDialog(
            onDismissRequest = { pendingUninstallSkillName = null },
            title = { Text("Remove skill?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Uninstall \"${skillToRemove.name}\" from this profile?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingUninstallSkillName = null
                        viewModel.uninstallSkill(skillToRemove.name)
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
                    onClick = { pendingUninstallSkillName = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val editor = uiState.skillEditor
    if (editor != null) {
        SkillEditorSheet(
            state = editor,
            onNameChange = { viewModel.onSkillEditorChanged(name = it) },
            onCategoryChange = { viewModel.onSkillEditorChanged(category = it) },
            onContentChange = { viewModel.onSkillEditorChanged(content = it) },
            onSave = viewModel::saveSkillEditor,
            onDismiss = viewModel::dismissSkillEditor,
        )
    }
}

@Composable
private fun FeaturedSkillCarouselCard(
    skill: SkillHubMeta,
    onInstall: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp),
        shape = HyloShapeTokens.LargeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = skill.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = skill.description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = skill.category.ifBlank { skill.source },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    maxLines = 1,
                )
                FilledTonalButton(
                    onClick = onInstall,
                    enabled = !skill.installed,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(if (skill.installed) "Installed" else "Install")
                }
            }
        }
    }
}

internal enum class SkillLocalFilter(val label: String) {
    ALL("All"),
    ENABLED("Enabled"),
    LOCKED("Locked"),
}

internal fun filterInstalledSkills(
    skills: List<InstalledSkillItem>,
    query: String,
    filter: SkillLocalFilter,
): List<InstalledSkillItem> {
    val q = query.trim()
    return skills.filter { skill ->
        val matchesStatus = when (filter) {
            SkillLocalFilter.ALL -> true
            SkillLocalFilter.ENABLED -> skill.enabled
            SkillLocalFilter.LOCKED -> skill.locked
        }
        val matchesQuery = q.isEmpty() ||
            skill.name.contains(q, ignoreCase = true) ||
            skill.description.contains(q, ignoreCase = true) ||
            skill.provenance.contains(q, ignoreCase = true) ||
            (skill.category?.contains(q, ignoreCase = true) == true)
        matchesStatus && matchesQuery
    }
}

internal fun formatSkillSubtitle(
    provenance: String,
    category: String?,
    name: String,
): String {
    val cleanProv = provenance.trim()
    val cleanCat = category?.trim().orEmpty()
    val cleanName = name.trim()
    val keepCat = cleanCat.isNotEmpty() &&
        !cleanCat.equals(cleanName, ignoreCase = true) &&
        !cleanCat.equals(cleanProv, ignoreCase = true)
    return when {
        cleanProv.isNotEmpty() && keepCat -> "$cleanProv · $cleanCat"
        cleanProv.isNotEmpty() -> cleanProv
        keepCat -> cleanCat
        else -> ""
    }
}

@Composable
private fun InstalledSkillRow(
    skill: InstalledSkillItem,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleLocked: () -> Unit,
    onEditSkill: () -> Unit,
    onUninstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val subtitle = remember(skill.provenance, skill.category, skill.name) {
        formatSkillSubtitle(skill.provenance, skill.category, skill.name)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("${AgentsStudioTestTags.SKILLS_ROW_PREFIX}${skill.name}"),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onEditSkill)
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        text = skill.name,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HyloSplitSwitchDivider()
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = skill.enabled,
                    onCheckedChange = { next ->
                        haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                        onToggleEnabled(next)
                    },
                    modifier = Modifier
                        .semantics { contentDescription = "Enable or disable skill ${skill.name}" }
                        .testTag("${AgentsStudioTestTags.SKILLS_TOGGLE_PREFIX}${skill.name}"),
                )
            }
            if (skill.description.isNotBlank()) {
                Text(
                    text = skill.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onEditSkill,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SKILL.md")
                }
                TextButton(
                    onClick = onToggleLocked,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (skill.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (skill.locked) "Locked" else "Lock")
                }
                if (skill.provenance == "hub" || skill.provenance == "agent") {
                    TextButton(
                        onClick = onUninstall,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove")
                    }
                }
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun SkillEditorSheet(
    state: SkillEditorState,
    onNameChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val initialContent = remember(state.skillName, state.isLoading) { state.content }
    var showDiscardConfirm by remember(state.skillName) { mutableStateOf(false) }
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
                ) { Text("Cancel") }
                Text(
                    text = if (state.isNew) "New Skill" else "SKILL.md",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onSave,
                    enabled = !state.isLoading && !state.isSaving && state.skillName.trim().isNotEmpty(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.SKILLS_EDITOR_SAVE_BUTTON),
                ) {
                    Text(if (state.isSaving) "Saving..." else "Save SKILL.md")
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
                if (state.isNew) {
                    OutlinedTextField(
                        value = state.skillName,
                        onValueChange = onNameChange,
                        label = { Text("Skill name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.category,
                        onValueChange = onCategoryChange,
                        label = { Text("Category (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = state.skillName,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(contentDescription = "Loading SKILL.md")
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
                            .testTag(AgentsStudioTestTags.SKILLS_EDITOR_INPUT),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                    )
                }
            }
        }
    }
}

// ── Toolsets ─────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ToolsetsSubPane(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 10.dp,
            end = 16.dp,
            bottom = 10.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "toolsets_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Toolsets (${uiState.toolsets.size})",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = viewModel::refreshToolsets) {
                    if (uiState.isLoadingToolsets) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh toolsets",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
        itemsIndexed(
            items = uiState.toolsets,
            key = { _, toolset -> toolset.name },
        ) { idx, toolset ->
            ToolsetRow(
                toolset = toolset,
                index = idx,
                count = uiState.toolsets.size,
                onToggle = { viewModel.toggleToolset(toolset.name, it) },
            )
        }
    }
}

@Composable
private fun ToolsetRow(
    toolset: ToolsetSummaryItem,
    index: Int,
    count: Int,
    onToggle: (Boolean) -> Unit,
) {
    val haptics = rememberHyloHaptics()
    SegmentedListItem(
        checked = toolset.enabled,
        onCheckedChange = { next ->
            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
            onToggle(next)
        },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Build,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (toolset.description.isNotBlank()) {
                    Text(
                        text = toolset.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${toolset.tools.size} tools · ${if (toolset.available) "ready" else "unavailable"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HyloSplitSwitchDivider()
                Switch(
                    checked = toolset.enabled,
                    onCheckedChange = null,
                )
            }
        },
        modifier = Modifier
            .hyloSegmentedListItem(index, count)
            .semantics { contentDescription = "Enable or disable toolset ${toolset.name}" }
            .testTag("${AgentsStudioTestTags.TOOLSET_TOGGLE_PREFIX}${toolset.name}"),
    ) {
        Text(
            text = toolset.label.ifBlank { toolset.name },
            style = MaterialTheme.typography.titleSmallEmphasized,
        )
    }
}

// ── Plugins ──────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun PluginsSubPane(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 10.dp,
            end = 16.dp,
            bottom = 10.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "plugins_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Plugins (${uiState.plugins.size})",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = viewModel::refreshPlugins) {
                    if (uiState.isLoadingPlugins) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh plugins",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
        itemsIndexed(
            items = uiState.plugins,
            key = { _, plugin -> plugin.name },
        ) { idx, plugin ->
            PluginRow(
                plugin = plugin,
                index = idx,
                count = uiState.plugins.size,
                onToggle = { viewModel.togglePlugin(plugin, it) },
            )
        }
    }
}

@Composable
private fun PluginRow(
    plugin: AgentPluginHubItem,
    index: Int,
    count: Int,
    onToggle: (Boolean) -> Unit,
) {
    val haptics = rememberHyloHaptics()
    SegmentedListItem(
        checked = plugin.effectiveEnabled,
        onCheckedChange = { next ->
            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
            onToggle(next)
        },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Extension,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (plugin.description.isNotBlank()) {
                    Text(
                        text = plugin.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${plugin.source.ifBlank { "plugin" }} · ${plugin.runtimeStatus.ifBlank { if (plugin.effectiveEnabled) "enabled" else "disabled" }}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HyloSplitSwitchDivider()
                Switch(
                    checked = plugin.effectiveEnabled,
                    onCheckedChange = null,
                )
            }
        },
        modifier = Modifier
            .hyloSegmentedListItem(index, count)
            .semantics { contentDescription = "Enable or disable plugin ${plugin.name}" }
            .testTag("${AgentsStudioTestTags.PLUGIN_TOGGLE_PREFIX}${plugin.name}"),
    ) {
        Text(
            text = "${plugin.name}${plugin.version.takeIf { it.isNotBlank() }?.let { " v$it" }.orEmpty()}",
            style = MaterialTheme.typography.titleSmallEmphasized,
        )
    }
}

// ── MCP Servers + OAuth Manager ──────────────────────────────────────────────────────────────────

@Composable
private fun McpSubPane(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    onLaunchExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddServerDialog by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteServerName by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 10.dp,
            end = 16.dp,
            bottom = 10.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "mcp_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { showAddServerDialog = true },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.MCP_ADD_BUTTON),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add MCP server", style = MaterialTheme.typography.labelLargeEmphasized)
                }
                OutlinedButton(
                    onClick = viewModel::reloadMcpServers,
                    enabled = !uiState.isReloadingMcp,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.MCP_RELOAD_BUTTON),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reload")
                }
            }
        }

        val activeOAuth = uiState.activeMcpOAuthFlow
        if (activeOAuth != null) {
            item(key = "mcp_oauth_banner") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp), contentDescription = "Awaiting MCP OAuth")
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Authorizing ${activeOAuth.serverName}...",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                            Text(
                                text = "Status: ${activeOAuth.status.ifBlank { "pending" }}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            )
                        }
                        TextButton(onClick = viewModel::cancelMcpOAuth) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }

        itemsIndexed(
            items = uiState.mcpServers,
            key = { _, entry -> entry.name },
        ) { idx, entry ->
            McpServerRow(
                entry = entry,
                index = idx,
                count = uiState.mcpServers.size,
                onToggleEnabled = { viewModel.toggleMcpServer(entry.name, it) },
                onTest = { viewModel.testMcpServer(entry.name) },
                onStartOAuth = { viewModel.startMcpOAuth(entry.name, onLaunchExternalUrl) },
                onDelete = { pendingDeleteServerName = entry.name },
            )
        }
    }

    val mcpToDelete = pendingDeleteServerName
    if (mcpToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteServerName = null },
            title = { Text("Remove MCP server?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Remove MCP server \"$mcpToDelete\" from configuration?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteServerName = null
                        viewModel.deleteMcpServer(mcpToDelete)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteServerName = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showAddServerDialog) {
        AddMcpServerDialog(
            onConfirm = { name, isHttp, target, args, auth, token ->
                showAddServerDialog = false
                viewModel.addMcpServer(name, isHttp, target, args, auth, token)
            },
            onDismiss = { showAddServerDialog = false },
        )
    }
}

@Composable
private fun McpServerRow(
    entry: MergedMcpServerEntry,
    index: Int,
    count: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onTest: () -> Unit,
    onStartOAuth: () -> Unit,
    onDelete: () -> Unit,
) {
    val cfg = entry.config
    val needsAuth = entry.statusLabel == "needs_auth" || cfg.auth.equals("oauth", ignoreCase = true)
    val haptics = rememberHyloHaptics()

    HyloRichSegmentedCard(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag("${AgentsStudioTestTags.MCP_ROW_PREFIX}${entry.name}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Hub,
                    contentDescription = null,
                    tint = if (entry.statusLabel == "connected") {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.name, style = MaterialTheme.typography.titleSmallEmphasized)
                    Text(
                        text = "${cfg.transport} · ${entry.statusLabel} · ${entry.toolCount} tools",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val endpoint = cfg.url ?: cfg.command
                    if (!endpoint.isNullOrBlank()) {
                        Text(
                            text = endpoint,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HyloSplitSwitchDivider()
                Switch(
                    checked = entry.enabled,
                    onCheckedChange = { next ->
                        haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                        onToggleEnabled(next)
                    },
                    modifier = Modifier.semantics {
                        contentDescription = "Enable or disable MCP server ${entry.name}"
                    },
                )
            }

            if (!entry.lastTestError.isNullOrBlank()) {
                Text(
                    text = entry.lastTestError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (!entry.lastTestTools.isNullOrEmpty()) {
                Text(
                    text = "Tools: ${entry.lastTestTools.take(6).joinToString(", ") { it.name }}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = onTest,
                    enabled = !entry.isTesting,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${AgentsStudioTestTags.MCP_TEST_BUTTON_PREFIX}${entry.name}"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (entry.isTesting) "Testing..." else "Test")
                }
                if (needsAuth || cfg.transport == "http") {
                    TextButton(
                        onClick = onStartOAuth,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("${AgentsStudioTestTags.MCP_OAUTH_BUTTON_PREFIX}${entry.name}"),
                    ) {
                        Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("OAuth")
                    }
                }
                if (cfg.source != "plugin") {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove")
                    }
                }
            }
        }
    }
}

@Composable
private fun AddMcpServerDialog(
    onConfirm: (name: String, isHttp: Boolean, urlOrCommand: String, args: String, auth: String, bearerToken: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var isHttp by rememberSaveable { mutableStateOf(true) }
    var target by rememberSaveable { mutableStateOf("") }
    var args by rememberSaveable { mutableStateOf("") }
    var authMode by rememberSaveable { mutableStateOf("none") }
    var bearerToken by remember { mutableStateOf("") }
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
                text = "Add MCP Server",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Server name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            HyloConnectedButtonGroup(
                items = listOf(true, false),
                selectedItem = isHttp,
                onSelect = { isHttp = it },
                labelProvider = { if (it) "HTTP" else "Stdio" },
            )
            OutlinedTextField(
                value = target,
                onValueChange = { target = it },
                label = { Text(if (isHttp) "Endpoint URL" else "Command") },
                placeholder = { Text(if (isHttp) "https://mcp.example.com/mcp" else "npx") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (isHttp) {
                HyloConnectedButtonGroup(
                    items = listOf("none", "oauth", "header"),
                    selectedItem = authMode,
                    onSelect = { authMode = it },
                    labelProvider = { it },
                )
                if (authMode == "header") {
                    OutlinedTextField(
                        value = bearerToken,
                        onValueChange = { bearerToken = it },
                        label = { Text("Bearer token") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                OutlinedTextField(
                    value = args,
                    onValueChange = { args = it },
                    label = { Text("Arguments (space-separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                        onConfirm(name, isHttp, target, args, authMode, bearerToken)
                    },
                    enabled = name.trim().isNotEmpty() && target.trim().isNotEmpty(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Add server", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}
