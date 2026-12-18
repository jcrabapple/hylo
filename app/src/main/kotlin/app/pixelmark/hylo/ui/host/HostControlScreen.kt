@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.host

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloWavyProgressBar
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily

@Composable
fun HostControlScreen(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenAppearanceSheet: () -> Unit,
    onOpenMachineSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
    onLaunchExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    linkPreviewsEnabled: Boolean = true,
    onLinkPreviewsChange: (Boolean) -> Unit = {},
    cronNotificationsEnabled: Boolean = true,
    onCronNotificationsChange: (Boolean) -> Unit = {},
    appMode: AppExperienceMode = AppExperienceMode.CLASSIC,
    onAppModeChange: (AppExperienceMode) -> Unit = {},
    userPreferences: UserPreferences = UserPreferences(
        linkPreviewsEnabled = linkPreviewsEnabled,
        cronNotificationsEnabled = cronNotificationsEnabled,
        appMode = appMode,
    ),
    onChatSettingsAction: (ChatSettingsAction) -> Unit = {},
    onNotificationSettingsAction: (NotificationSettingsAction) -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(HostControlTestTags.ROOT),
    ) {
        // 4-tab Host Control Plane segmented strip
        HyloConnectedButtonGroup(
            items = HostControlTab.entries,
            selectedItem = uiState.selectedTab,
            onSelect = viewModel::selectTab,
            labelProvider = { it.label },
            itemTestTag = { "${HostControlTestTags.TAB_PREFIX}${it.name}" },
            accessibilityRole = Role.Tab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        if (uiState.isLoading || uiState.isBusy) {
            HyloWavyProgressBar(
                strokeWidth = 2.5.dp,
                contentDescription = "Loading host data",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag(HostControlTestTags.LOADING_INDICATOR),
            )
        }

        // Inline banner / error surface
        val feedback = uiState.errorMessage ?: uiState.bannerMessage
        val isError = uiState.errorMessage != null
        if (!feedback.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (isError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer
                },
                contentColor = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = viewModel::clearBanner,
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss message",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        val isRawYamlEditor = uiState.selectedTab == HostControlTab.CONFIG &&
            uiState.configSubMode == ConfigSubMode.RAW_YAML
        if (isRawYamlEditor) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                HostControlTabContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onOpenMachineSheet = onOpenMachineSheet,
                    onRequestAddMachine = onRequestAddMachine,
                    onLaunchExternalUrl = onLaunchExternalUrl,
                    linkPreviewsEnabled = linkPreviewsEnabled,
                    onLinkPreviewsChange = onLinkPreviewsChange,
                    cronNotificationsEnabled = cronNotificationsEnabled,
                    onCronNotificationsChange = onCronNotificationsChange,
                    appMode = appMode,
                    onAppModeChange = onAppModeChange,
                    userPreferences = userPreferences,
                    onChatSettingsAction = onChatSettingsAction,
                    onNotificationSettingsAction = onNotificationSettingsAction,
                )
            }
        } else {
            PullToRefreshBox(
                isRefreshing = uiState.isLoading,
                onRefresh = viewModel::refreshCurrentSection,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                HostControlTabContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onOpenMachineSheet = onOpenMachineSheet,
                    onRequestAddMachine = onRequestAddMachine,
                    onLaunchExternalUrl = onLaunchExternalUrl,
                    linkPreviewsEnabled = linkPreviewsEnabled,
                    onLinkPreviewsChange = onLinkPreviewsChange,
                    cronNotificationsEnabled = cronNotificationsEnabled,
                    onCronNotificationsChange = onCronNotificationsChange,
                    appMode = appMode,
                    onAppModeChange = onAppModeChange,
                    userPreferences = userPreferences,
                    onChatSettingsAction = onChatSettingsAction,
                    onNotificationSettingsAction = onNotificationSettingsAction,
                )
            }
        }
    }
}

@Composable
private fun HostControlTabContent(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenAppearanceSheet: () -> Unit,
    onOpenMachineSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
    onLaunchExternalUrl: (String) -> Unit,
    linkPreviewsEnabled: Boolean,
    onLinkPreviewsChange: (Boolean) -> Unit,
    cronNotificationsEnabled: Boolean,
    onCronNotificationsChange: (Boolean) -> Unit,
    appMode: AppExperienceMode,
    onAppModeChange: (AppExperienceMode) -> Unit,
    userPreferences: UserPreferences,
    onChatSettingsAction: (ChatSettingsAction) -> Unit,
    onNotificationSettingsAction: (NotificationSettingsAction) -> Unit,
) {
    when (uiState.selectedTab) {
        HostControlTab.WORKSPACE -> WorkspaceFilesGitPane(
            uiState = uiState,
            viewModel = viewModel,
            onLaunchExternalUrl = onLaunchExternalUrl,
        )

        HostControlTab.RUNTIME -> RuntimeAndMemoryPane(
            uiState = uiState,
            viewModel = viewModel,
        )

        HostControlTab.CONFIG -> ConfigAndEnvPane(
            uiState = uiState,
            viewModel = viewModel,
            onOpenAppearanceSheet = onOpenAppearanceSheet,
            linkPreviewsEnabled = linkPreviewsEnabled,
            onLinkPreviewsChange = onLinkPreviewsChange,
            cronNotificationsEnabled = cronNotificationsEnabled,
            onCronNotificationsChange = onCronNotificationsChange,
            appMode = appMode,
            onAppModeChange = onAppModeChange,
            userPreferences = userPreferences,
            onChatSettingsAction = onChatSettingsAction,
            onNotificationSettingsAction = onNotificationSettingsAction,
        )

        HostControlTab.OPS -> OpsAndAnalyticsPane(
            uiState = uiState,
            viewModel = viewModel,
            onOpenMachineSheet = onOpenMachineSheet,
            onRequestAddMachine = onRequestAddMachine,
        )
    }
}

@Composable
private fun hostPillColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
)

@Composable
internal fun HostSubModePill(
    label: String,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    FilterChip(
        selected = selected,
        onClick = {
            haptics(HyloHapticEvent.TICK)
            onClick()
        },
        shape = HyloShapeTokens.Full,
        colors = hostPillColors(),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
        leadingIcon = {
            Icon(
                imageVector = if (selected) Icons.Rounded.Check else icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMediumEmphasized,
            )
        },
        modifier = modifier,
    )
}

@Composable
internal fun HostOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
) {
    val haptics = rememberHyloHaptics()
    FilterChip(
        selected = selected,
        onClick = {
            haptics(HyloHapticEvent.TICK)
            onClick()
        },
        shape = HyloShapeTokens.Full,
        colors = hostPillColors(),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            null
        },
        label = {
            Text(
                text = label,
                style = if (monospace) {
                    MaterialTheme.typography.labelMediumEmphasized.copy(fontFamily = HyloMonoFontFamily)
                } else {
                    MaterialTheme.typography.labelMediumEmphasized
                },
            )
        },
        modifier = modifier,
    )
}
