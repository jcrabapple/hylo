package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.ui.common.HubNoticeBanner

@Composable
fun RoutinesHubScreen(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    modifier: Modifier = Modifier,
    onLaunchTemplatePrompt: (profileName: String, prompt: String, sendImmediately: Boolean) -> Unit = { _, _, _ -> },
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(RoutinesTestTags.ROOT),
    ) {
        // Sub-navigation segmented strip
        HyloConnectedButtonGroup(
            items = RoutinesHubTab.entries,
            selectedItem = uiState.selectedTab,
            onSelect = viewModel::selectTab,
            labelProvider = { tab ->
                if (tab == RoutinesHubTab.INBOX && uiState.unreadInboxCount > 0) {
                    "${tab.label} (${uiState.unreadInboxCount})"
                } else {
                    tab.label
                }
            },
            itemTestTag = { "${RoutinesTestTags.TAB_PREFIX}${it.name}" },
            accessibilityRole = Role.Tab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        // Inline status / error banner
        val notice = uiState.notice
        if (notice != null && notice.message.isNotBlank()) {
            HubNoticeBanner(
                notice = notice,
                onDismiss = viewModel::clearBanner,
                onReconnect = onReconnect,
                onSignInAgain = onSignInAgain,
                onRetryFallback = viewModel::refreshCurrentTab,
                dismissContentDescription = "Dismiss message",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (uiState.isLoading && uiState.cronJobs.isEmpty() && uiState.eventTriggers.isEmpty() && uiState.blueprints.isEmpty() && uiState.kanbanColumns.isEmpty() && uiState.inboxItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                HyloLoadingIndicator(contentDescription = "Loading routines")
            }
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (uiState.selectedTab) {
                    RoutinesHubTab.CRON -> CronRoutinesPane(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenSession = onOpenSession,
                        onLaunchTemplatePrompt = onLaunchTemplatePrompt,
                    )

                    RoutinesHubTab.BLUEPRINTS -> BlueprintsGalleryPane(
                        uiState = uiState,
                        viewModel = viewModel,
                    )

                    RoutinesHubTab.INBOX -> CronInboxPane(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenSession = onOpenSession,
                    )

                    RoutinesHubTab.KANBAN -> KanbanBoardPane(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenSession = onOpenSession,
                    )
                }
            }
        }
    }
}
