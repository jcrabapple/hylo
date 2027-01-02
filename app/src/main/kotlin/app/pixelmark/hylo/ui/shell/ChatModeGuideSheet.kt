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
import androidx.annotation.StringRes
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.pixelmark.hylo.R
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
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
)

private val CLASSIC_MODE_TIPS = listOf(
    ModeGuideTip(
        icon = Icons.Rounded.Groups,
        titleRes = R.string.shell_tip_classic_teammates_title,
        descriptionRes = R.string.shell_tip_classic_teammates_desc,
    ),
    ModeGuideTip(
        icon = Icons.Rounded.SwitchAccount,
        titleRes = R.string.shell_tip_classic_switcher_title,
        descriptionRes = R.string.shell_tip_classic_switcher_desc,
    ),
    ModeGuideTip(
        icon = Icons.Rounded.FilterList,
        titleRes = R.string.shell_tip_classic_filters_title,
        descriptionRes = R.string.shell_tip_classic_filters_desc,
    ),
    ModeGuideTip(
        icon = Icons.Rounded.TouchApp,
        titleRes = R.string.shell_tip_classic_manage_title,
        descriptionRes = R.string.shell_tip_classic_manage_desc,
    ),
)

private val BOT_MODE_TIPS = listOf(
    ModeGuideTip(
        icon = Icons.Rounded.SmartToy,
        titleRes = R.string.shell_tip_bot_dashboard_title,
        descriptionRes = R.string.shell_tip_bot_dashboard_desc,
    ),
    ModeGuideTip(
        icon = Icons.Rounded.PushPin,
        titleRes = R.string.shell_tip_bot_pin_title,
        descriptionRes = R.string.shell_tip_bot_pin_desc,
    ),
    ModeGuideTip(
        icon = Icons.Rounded.UnfoldLess,
        titleRes = R.string.shell_tip_bot_collapse_title,
        descriptionRes = R.string.shell_tip_bot_collapse_desc,
    ),
    ModeGuideTip(
        icon = Icons.Rounded.Tune,
        titleRes = R.string.shell_tip_bot_filters_title,
        descriptionRes = R.string.shell_tip_bot_filters_desc,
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
                        text = stringResource(R.string.shell_mode_guide_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(
                            if (activeMode == AppExperienceMode.BOT_FIRST) {
                                R.string.shell_mode_guide_using_bot
                            } else {
                                R.string.shell_mode_guide_using_classic
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.primary,
                    )
                }
            }

            val classicModeLabel = stringResource(R.string.shell_mode_classic)
            val botModeLabel = stringResource(R.string.shell_mode_bot)
            HyloConnectedButtonGroup(
                items = listOf(AppExperienceMode.CLASSIC, AppExperienceMode.BOT_FIRST),
                selectedItem = inspectedMode,
                onSelect = { inspectedMode = it },
                labelProvider = { mode ->
                    when (mode) {
                        AppExperienceMode.CLASSIC -> classicModeLabel
                        AppExperienceMode.BOT_FIRST -> botModeLabel
                    }
                },
                itemTestTag = { "${StudioDeckTestTags.MODE_GUIDE_TAB_PREFIX}${it.name}" },
                accessibilityRole = Role.Tab,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(
                    if (inspectedMode == AppExperienceMode.BOT_FIRST) {
                        R.string.shell_mode_guide_bot_summary
                    } else {
                        R.string.shell_mode_guide_classic_summary
                    },
                ),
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
                                text = stringResource(tip.descriptionRes),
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
                            text = stringResource(tip.titleRes),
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
                            text = stringResource(
                                if (otherMode == AppExperienceMode.BOT_FIRST) {
                                    R.string.shell_mode_guide_switch_to_bot
                                } else {
                                    R.string.shell_mode_guide_switch_to_classic
                                },
                            ),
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
                        Text(stringResource(R.string.shell_action_got_it))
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
                        Text(stringResource(R.string.shell_action_close))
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
                            text = stringResource(
                                if (inspectedMode == AppExperienceMode.BOT_FIRST) {
                                    R.string.shell_mode_guide_switch_to_bot
                                } else {
                                    R.string.shell_mode_guide_switch_to_classic
                                },
                            ),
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
