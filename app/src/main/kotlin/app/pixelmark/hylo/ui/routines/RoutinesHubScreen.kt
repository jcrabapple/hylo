package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.ui.common.HubNoticeBanner
import app.pixelmark.hylo.ui.inbox.HyloInboxHubHost
import app.pixelmark.hylo.ui.inbox.InboxHubBindings
import app.pixelmark.hylo.ui.inbox.JobRuleBottomSheet
import app.pixelmark.hylo.ui.inbox.resolveOrDraftJobRule

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinesHubScreen(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    modifier: Modifier = Modifier,
    onLaunchTemplatePrompt: (profileName: String, prompt: String, sendImmediately: Boolean) -> Unit = { _, _, _ -> },
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
    inboxBindings: InboxHubBindings? = null,
    onOpenNotificationSettings: (() -> Unit)? = null,
    showInboxTab: Boolean = true,
) {
    var editingJobRule by remember { mutableStateOf<InboxJobRuleEntity?>(null) }

    LaunchedEffect(showInboxTab, uiState.selectedTab) {
        if (!showInboxTab && uiState.selectedTab == RoutinesHubTab.INBOX) {
            viewModel.selectTab(RoutinesHubTab.CRON)
        }
    }

    val visibleTabs = remember(showInboxTab) {
        if (showInboxTab) {
            RoutinesHubTab.entries
        } else {
            RoutinesHubTab.entries.filter { it != RoutinesHubTab.INBOX }
        }
    }

    val effectiveUnreadInboxCount = if (inboxBindings?.isPaired == true) {
        inboxBindings.totalUnreadCount
    } else {
        uiState.unreadInboxCount
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(RoutinesTestTags.ROOT),
    ) {
        // Sub-navigation segmented strip
        HyloConnectedButtonGroup(
            items = visibleTabs,
            selectedItem = if (!showInboxTab && uiState.selectedTab == RoutinesHubTab.INBOX) {
                RoutinesHubTab.CRON
            } else {
                uiState.selectedTab
            },
            onSelect = viewModel::selectTab,
            labelProvider = { tab ->
                if (tab == RoutinesHubTab.INBOX && effectiveUnreadInboxCount > 0) {
                    "${tab.label} ($effectiveUnreadInboxCount)"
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

        if (uiState.isLoading && uiState.cronJobs.isEmpty() && uiState.eventTriggers.isEmpty() && uiState.blueprints.isEmpty() && uiState.kanbanColumns.isEmpty() && uiState.inboxItems.isEmpty() && inboxBindings?.isPaired != true) {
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
                    RoutinesHubTab.CRON -> {
                        val pairedBindings = inboxBindings?.takeIf { it.isPaired }
                        val isPairedInbox = pairedBindings != null
                        val nowEpochSec = System.currentTimeMillis() / 1000.0
                        val isGlobalMuted = pairedBindings != null && (
                            pairedBindings.server?.dndHard == true ||
                                (pairedBindings.server?.muteAllUntilEpochSec ?: 0.0) > nowEpochSec
                            )
                        CronRoutinesPane(
                            uiState = uiState,
                            viewModel = viewModel,
                            onOpenSession = onOpenSession,
                            onLaunchTemplatePrompt = onLaunchTemplatePrompt,
                            isPairedInbox = isPairedInbox,
                            isPairedInboxGlobalMuted = isGlobalMuted,
                            findPairedJobRule = if (pairedBindings != null) {
                                { profileName, jobId -> pairedBindings.findJobRule(profileName, jobId) }
                            } else {
                                null
                            },
                            onOpenPairedJobRule = if (pairedBindings != null) {
                                { job ->
                                    editingJobRule = pairedBindings.resolveOrDraftJobRule(job)
                                }
                            } else {
                                null
                            },
                            onOpenPairedInboxRules = if (pairedBindings != null) {
                                {
                                    onOpenNotificationSettings?.invoke()
                                }
                            } else {
                                null
                            },
                        )
                    }

                    RoutinesHubTab.BLUEPRINTS -> BlueprintsGalleryPane(
                        uiState = uiState,
                        viewModel = viewModel,
                    )

                    RoutinesHubTab.INBOX -> {
                        if (showInboxTab) {
                            HyloInboxHubHost(
                                routinesUiState = uiState,
                                routinesViewModel = viewModel,
                                onOpenSession = onOpenSession,
                                onLaunchTemplatePrompt = onLaunchTemplatePrompt,
                                inboxBindings = inboxBindings,
                                onOpenNotificationSettings = onOpenNotificationSettings,
                            )
                        }
                    }

                    RoutinesHubTab.KANBAN -> KanbanBoardPane(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenSession = onOpenSession,
                    )
                }
            }
        }
    }

    val ruleTarget = editingJobRule
    if (ruleTarget != null && inboxBindings != null) {
        JobRuleBottomSheet(
            rule = ruleTarget,
            onDismiss = { editingJobRule = null },
            onSave = { request ->
                inboxBindings.onUpdateJobRule(ruleTarget.profileName, ruleTarget.jobId, request)
                editingJobRule = null
            },
        )
    }
}

