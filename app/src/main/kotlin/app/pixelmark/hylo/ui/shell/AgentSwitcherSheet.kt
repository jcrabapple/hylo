@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily

/**
 * Agent Switcher modal sheet with per-Agent HCT polygon stamps and Appearance/Motion footer
 * (`D15`, `docs/creative/DIRECTION-wave1-m3e.md` §5.C).
 */
@Composable
fun AgentSwitcherSheet(
    machineId: String,
    activeProfileName: String,
    profiles: List<AgentProfileEntity>,
    preferences: UserPreferences,
    onSelectAgentProfile: (String) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteSourceChange: (PaletteSourceMode) -> Unit,
    onAmoledDarkChange: (Boolean) -> Unit,
    onCalmerMotionChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onLinkPreviewsChange: (Boolean) -> Unit = {},
    onOpenTeammateDm: ((AgentProfileEntity) -> Unit)? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val effectiveProfiles = remember(profiles, activeProfileName, machineId) {
        if (profiles.isNotEmpty()) {
            profiles
        } else {
            val fallbackName = activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            listOf(
                AgentProfileEntity(
                    machineId = machineId,
                    profileName = fallbackName,
                    displayName = AgentProfileEntity.formatDefaultProfileDisplayName(fallbackName),
                    description = "Active profile",
                    modelName = "default",
                    providerName = "",
                    seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile(fallbackName),
                    shapeId = AgentIdentityDefaults.defaultShapeIdForProfile(fallbackName),
                    isActiveOnHost = true,
                    updatedAtEpochMs = 0L,
                ),
            )
        }
    }

    val haptics = rememberHyloHaptics()
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Switch agent",
                modifier = Modifier
                    .semantics { heading() }
                    .testTag(StudioDeckTestTags.AGENT_SWITCHER_SHEET_HEADER),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                effectiveProfiles.forEachIndexed { index, profile ->
                    val isActive = profile.profileName == activeProfileName
                    val agentScheme = remember(profile.seedColorArgb, effectiveDark) {
                        HyloPaletteEngine.buildColorScheme(
                            seed = Color(profile.seedColorArgb),
                            darkTheme = effectiveDark,
                            amoledBlack = false,
                        )
                    }
                    val cleanModel = profile.modelName.trim()
                    val cleanProvider = profile.providerName.trim()
                    val modelSegment = when {
                        cleanModel.isBlank() -> "default"
                        cleanProvider.isBlank() ||
                            cleanModel.startsWith("$cleanProvider/", ignoreCase = true) ||
                            cleanModel.startsWith("$cleanProvider-", ignoreCase = true) ||
                            cleanModel.contains('/') -> cleanModel
                        else -> "$cleanProvider/$cleanModel"
                    }
                    val resolvedName = profile.displayLabel()

                    SegmentedListItem(
                        selected = isActive,
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onSelectAgentProfile(profile.profileName)
                        },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = effectiveProfiles.size,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = 64.dp,
                            )
                            .testTag("${StudioDeckTestTags.AGENT_ROW_PREFIX}${profile.profileName}"),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTrailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedSupportingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        leadingContent = {
                            AgentPolygonAvatar(
                                shapeId = AgentShapeId.fromIdOrDefault(profile.shapeId),
                                contentDescription = null,
                                monogram = profile.displayName.take(1).uppercase(),
                                active = isActive,
                                visualSize = 44.dp,
                                containerColor = agentScheme.primary,
                                contentColor = agentScheme.onPrimary,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = "@${profile.profileName} • $modelSegment",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                AnimatedVisibility(
                                    visible = isActive,
                                    enter = scaleIn(animationSpec = HyloMotion.spatialFast()) +
                                        fadeIn(animationSpec = HyloMotion.effectsFast()),
                                    exit = scaleOut(animationSpec = HyloMotion.spatialFast()) +
                                        fadeOut(animationSpec = HyloMotion.effectsFast()),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected agent",
                                    )
                                }
                                if (onOpenTeammateDm != null) {
                                    IconButton(
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onOpenTeammateDm(profile)
                                        },
                                        modifier = Modifier
                                            .defaultMinSize(
                                                minWidth = HyloMotion.MinimumTouchTarget,
                                                minHeight = HyloMotion.MinimumTouchTarget,
                                            )
                                            .testTag("${StudioDeckTestTags.AGENT_ROW_DM_PREFIX}${profile.profileName}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                                            contentDescription = "Open DM with $resolvedName",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        },
                        verticalAlignment = Alignment.CenterVertically,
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

            Text(
                text = "Appearance & motion",
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AppearanceControlsSection(
                preferences = preferences,
                onThemeModeChange = onThemeModeChange,
                onPaletteSourceChange = onPaletteSourceChange,
                onAmoledDarkChange = onAmoledDarkChange,
                onCalmerMotionChange = onCalmerMotionChange,
                onLinkPreviewsChange = onLinkPreviewsChange,
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
