@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens

private data class ModeGuideTip(
    val icon: ImageVector,
    val title: String,
    val description: String,
)

private val CLASSIC_MODE_TIPS = listOf(
    ModeGuideTip(
        icon = Icons.Rounded.Groups,
        title = "Teammates chips",
        description = "Tap any teammate chip at the top to jump straight into their persistent DM thread. Long-press a chip to start a brand-new chat with that teammate.",
    ),
    ModeGuideTip(
        icon = Icons.Rounded.SwitchAccount,
        title = "Agent switcher",
        description = "Tap the polygon avatar in the top-right to switch your active agent profile, update the chat list and theme accent, or access quick Appearance settings.",
    ),
    ModeGuideTip(
        icon = Icons.Rounded.FilterList,
        title = "Cross-profile & history filters",
        description = "Use the filter chips under search to include Other profiles, Cron runs, or Archived sessions without switching your active agent.",
    ),
    ModeGuideTip(
        icon = Icons.Rounded.TouchApp,
        title = "Manage chats quickly",
        description = "Long-press any conversation to pin, rename, archive, delete, or select multiple sessions for bulk cleanup.",
    ),
)

private val BOT_MODE_TIPS = listOf(
    ModeGuideTip(
        icon = Icons.Rounded.SmartToy,
        title = "All bots in one dashboard",
        description = "Every bot appears in one unified list with its latest sessions. Tap a bot's header to open its main DM, or tap a session underneath to resume it.",
    ),
    ModeGuideTip(
        icon = Icons.Rounded.PushPin,
        title = "Pin, hide & inspect bots",
        description = "Long-press a bot header (or tap its menu) to pin favorites to the top, hide bots you rarely use, browse all sessions, or jump to that bot's routines.",
    ),
    ModeGuideTip(
        icon = Icons.Rounded.UnfoldLess,
        title = "Collapse & focus",
        description = "Tap the chevron on any bot card to collapse its recent sessions for a compact overview when running many bots.",
    ),
    ModeGuideTip(
        icon = Icons.Rounded.Tune,
        title = "View filters & Appearance",
        description = "Use the filter button next to search for Unread & attention only, hidden bots, cron, or archived threads—and tap the top-right palette button for theme & motion.",
    ),
)

/**
 * Concise, scannable guide explaining Classic Mode and Bot Mode workflows (including Teammates chips
 * gestures and top-bar controls), with a one-tap switch between modes.
 */
@Composable
internal fun ChatModeGuideSheet(
    activeMode: AppExperienceMode,
    onSelectAppMode: (AppExperienceMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var inspectedMode by rememberSaveable(activeMode) { mutableStateOf(activeMode) }
    val tips = if (inspectedMode == AppExperienceMode.BOT_FIRST) BOT_MODE_TIPS else CLASSIC_MODE_TIPS
    val isViewingActiveMode = inspectedMode == activeMode

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(StudioDeckTestTags.MODE_GUIDE_SHEET),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "How Chat Modes Work",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = if (activeMode == AppExperienceMode.BOT_FIRST) {
                            "Currently using Bot Mode"
                        } else {
                            "Currently using Classic Mode"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.primary,
                    )
                }
            }

            HyloConnectedButtonGroup(
                items = listOf(AppExperienceMode.CLASSIC, AppExperienceMode.BOT_FIRST),
                selectedItem = inspectedMode,
                onSelect = { inspectedMode = it },
                labelProvider = { mode ->
                    when (mode) {
                        AppExperienceMode.CLASSIC -> "Classic Mode"
                        AppExperienceMode.BOT_FIRST -> "Bot Mode"
                    }
                },
                itemTestTag = { "${StudioDeckTestTags.MODE_GUIDE_TAB_PREFIX}${it.name}" },
                accessibilityRole = Role.Tab,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = if (inspectedMode == AppExperienceMode.BOT_FIRST) {
                    "Designed for multi-bot workflows: see all of your bots and their recent conversations together at a glance."
                } else {
                    "Focused around one active agent's chat list, with quick-access Teammates chips and an agent switcher in the header."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant,
            )

            HyloSegmentedListGroup {
                tips.forEachIndexed { index, tip ->
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = tips.size,
                        ),
                        colors = HyloSegmentedListDefaults.colors(),
                        leadingContent = {
                            Surface(
                                shape = HyloShapeTokens.Medium,
                                color = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = tip.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        },
                        supportingContent = {
                            Text(
                                text = tip.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        },
                        modifier = Modifier.hyloSegmentedListItem(
                            index = index,
                            count = tips.size,
                        ),
                    ) {
                        Text(
                            text = tip.title,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isViewingActiveMode) {
                    val otherMode = if (activeMode == AppExperienceMode.BOT_FIRST) {
                        AppExperienceMode.CLASSIC
                    } else {
                        AppExperienceMode.BOT_FIRST
                    }
                    OutlinedButton(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            onSelectAppMode(otherMode)
                            onDismiss()
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(StudioDeckTestTags.MODE_GUIDE_SWITCH_BUTTON),
                    ) {
                        Text(
                            text = if (otherMode == AppExperienceMode.BOT_FIRST) {
                                "Switch to Bot Mode"
                            } else {
                                "Switch to Classic Mode"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onDismiss()
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Got it")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onDismiss()
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Close")
                    }
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            onSelectAppMode(inspectedMode)
                            onDismiss()
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(StudioDeckTestTags.MODE_GUIDE_SWITCH_BUTTON),
                    ) {
                        Text(
                            text = if (inspectedMode == AppExperienceMode.BOT_FIRST) {
                                "Switch to Bot Mode"
                            } else {
                                "Switch to Classic Mode"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
