@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.shell

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics

/**
 * Standalone Appearance & Motion quick-settings bottom sheet (`Card Req 2`,
 * `docs/creative/DIRECTION-wave1-m3e.md` §5.C & §5.D).
 */
@Composable
fun AppearanceSheet(
    preferences: UserPreferences,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteSourceChange: (PaletteSourceMode) -> Unit,
    onAmoledDarkChange: (Boolean) -> Unit,
    onCalmerMotionChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onLinkPreviewsChange: (Boolean) -> Unit = {},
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Appearance & motion",
                style = MaterialTheme.typography.headlineSmallEmphasized,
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

/**
 * Shared SegmentedListItem + Connected ToggleButton Appearance & Motion group used inside both
 * [AgentSwitcherSheet] and [AppearanceSheet] (`docs/creative/DIRECTION-wave1-m3e.md` §5.C).
 */
@Composable
fun AppearanceControlsSection(
    preferences: UserPreferences,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteSourceChange: (PaletteSourceMode) -> Unit,
    onAmoledDarkChange: (Boolean) -> Unit,
    onCalmerMotionChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onLinkPreviewsChange: (Boolean) -> Unit = {},
) {
    val haptics = rememberHyloHaptics()
    val systemDark = isSystemInDarkTheme()
    val isDarkActive = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val paletteOptions = listOf(
        PaletteSourceMode.AGENT_SEED to "Agent",
        PaletteSourceMode.DYNAMIC_WALLPAPER to "Dynamic",
        PaletteSourceMode.HYLO_SIGNATURE to "Hylo",
    )
    val themeOptions = listOf(
        ThemeMode.SYSTEM to "System",
        ThemeMode.LIGHT to "Light",
        ThemeMode.DARK to "Dark",
    )

    val scheme = MaterialTheme.colorScheme
    val toggleButtonColors = ToggleButtonDefaults.colors(
        containerColor = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        disabledContainerColor = scheme.onSurface.copy(alpha = 0.1f),
        disabledContentColor = scheme.onSurfaceVariant.copy(alpha = 0.38f),
        checkedContainerColor = scheme.primary,
        checkedContentColor = scheme.onPrimary,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 1. Palette Source Connected ButtonGroup
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 5),
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            supportingContent = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    paletteOptions.forEachIndexed { index, (source, label) ->
                        val shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            paletteOptions.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                        ToggleButton(
                            checked = preferences.paletteSource == source,
                            onCheckedChange = {
                                haptics(HyloHapticEvent.TICK)
                                onPaletteSourceChange(source)
                            },
                            shapes = shapes,
                            colors = toggleButtonColors,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .semantics { role = Role.RadioButton }
                                .testTag("${StudioDeckTestTags.PALETTE_OPTION_PREFIX}${source.name}"),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            content = {
                Text(
                    text = "Palette source",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
            },
        )

        // 2. Theme Mode Connected ButtonGroup
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(index = 1, count = 5),
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            supportingContent = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    themeOptions.forEachIndexed { index, (mode, label) ->
                        val shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            themeOptions.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                        ToggleButton(
                            checked = preferences.themeMode == mode,
                            onCheckedChange = {
                                haptics(HyloHapticEvent.TICK)
                                onThemeModeChange(mode)
                            },
                            shapes = shapes,
                            colors = toggleButtonColors,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .semantics { role = Role.RadioButton }
                                .testTag("${StudioDeckTestTags.THEME_OPTION_PREFIX}${mode.name}"),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            content = {
                Text(
                    text = "Theme",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
            },
        )

        // 3. AMOLED Pure-Black Override Switch
        SegmentedListItem(
            checked = preferences.amoledDark,
            onCheckedChange = { next ->
                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                onAmoledDarkChange(next)
            },
            shapes = ListItemDefaults.segmentedShapes(index = 2, count = 5),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(
                    minWidth = HyloMotion.MinimumTouchTarget,
                    minHeight = HyloMotion.MinimumTouchTarget,
                )
                .testTag(StudioDeckTestTags.AMOLED_SWITCH),
            enabled = isDarkActive,
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            supportingContent = {
                Text(
                    text = "Pure #000000 OLED surface plane in dark theme",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            trailingContent = {
                Switch(
                    checked = preferences.amoledDark,
                    onCheckedChange = null,
                    enabled = isDarkActive,
                )
            },
            verticalAlignment = Alignment.CenterVertically,
            content = {
                Text(
                    text = "AMOLED Black",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
            },
        )

        // 4. Calmer Motion Accessibility Switch
        SegmentedListItem(
            checked = preferences.calmerMotion,
            onCheckedChange = { next ->
                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                onCalmerMotionChange(next)
            },
            shapes = ListItemDefaults.segmentedShapes(index = 3, count = 5),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(
                    minWidth = HyloMotion.MinimumTouchTarget,
                    minHeight = HyloMotion.MinimumTouchTarget,
                )
                .testTag(StudioDeckTestTags.CALMER_MOTION_SWITCH),
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            supportingContent = {
                Text(
                    text = "Replace spring bounce with standard damping",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            trailingContent = {
                Switch(
                    checked = preferences.calmerMotion,
                    onCheckedChange = null,
                )
            },
            verticalAlignment = Alignment.CenterVertically,
            content = {
                Text(
                    text = "Calmer motion",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
            },
        )

        // 5. Link Previews in Chat Switch
        SegmentedListItem(
            checked = preferences.linkPreviewsEnabled,
            onCheckedChange = { next ->
                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                onLinkPreviewsChange(next)
            },
            shapes = ListItemDefaults.segmentedShapes(index = 4, count = 5),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(
                    minWidth = HyloMotion.MinimumTouchTarget,
                    minHeight = HyloMotion.MinimumTouchTarget,
                )
                .testTag(StudioDeckTestTags.LINK_PREVIEWS_SWITCH),
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            supportingContent = {
                Text(
                    text = "Show rich preview cards for web links in messages",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            trailingContent = {
                Switch(
                    checked = preferences.linkPreviewsEnabled,
                    onCheckedChange = null,
                )
            },
            verticalAlignment = Alignment.CenterVertically,
            content = {
                Text(
                    text = "Link previews in chat",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
            },
        )
    }
}
