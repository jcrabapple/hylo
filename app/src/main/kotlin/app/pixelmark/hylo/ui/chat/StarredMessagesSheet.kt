@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.ui.common.LocalUserProfile

/**
 * Reusable M3E bottom sheet for browsing per-chat or cross-chat starred messages (`K3`).
 * Keeps saved-copy expansion inline (never stacking a dialog on top of the sheet).
 */
@Composable
fun StarredMessagesSheet(
    title: String,
    subtitle: String,
    favorites: List<StarredMessageRecord>,
    showSessionTitle: Boolean,
    isMessageLoadedInCurrentThread: ((StarredMessageRecord) -> Boolean)? = null,
    onJumpToMessage: ((StarredMessageRecord) -> Unit)? = null,
    onOpenSession: ((StarredMessageRecord) -> Unit)? = null,
    onUnstar: (StarredMessageRecord) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Expanded)
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    val expandedKeys = remember { mutableStateMapOf<String, Boolean>() }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag(ChatTestTags.CHAT_STARRED_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            if (favorites.isEmpty()) {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_starred_empty_title),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.chat_starred_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "starred_group") {
                        HyloSegmentedListGroup {
                            favorites.forEachIndexed { index, record ->
                                val itemKey = "${record.machineId}::${record.profileName}::${record.sessionId}::${record.messageId}"
                                val isLoaded = isMessageLoadedInCurrentThread?.invoke(record) ?: false
                                val isExpanded = expandedKeys[itemKey] == true
                                val userProfile = LocalUserProfile.current
                                val roleLabel = if (record.role.equals("user", ignoreCase = true)) {
                                    userProfile.resolvedDisplayName
                                } else {
                                    stringResource(R.string.chat_starred_role_assistant)
                                }
                                val canJump = isLoaded && onJumpToMessage != null
                                val itemModifier = Modifier
                                    .hyloSegmentedListItem(index = index, count = favorites.size)
                                    .testTag("${ChatTestTags.CHAT_STARRED_ITEM_PREFIX}${record.messageId}")
                                val itemContent: @Composable () -> Unit = {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Surface(
                                                shape = HyloShapeTokens.ExtraSmall,
                                                color = if (record.role.equals("user", ignoreCase = true)) {
                                                    colorScheme.primaryContainer
                                                } else {
                                                    colorScheme.surfaceContainerHighest
                                                },
                                                contentColor = if (record.role.equals("user", ignoreCase = true)) {
                                                    colorScheme.onPrimaryContainer
                                                } else {
                                                    colorScheme.onSurfaceVariant
                                                },
                                            ) {
                                                Text(
                                                    text = roleLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                            if (showSessionTitle && record.sessionTitle.isNotBlank()) {
                                                Text(
                                                    text = record.sessionTitle,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            } else {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                            IconButton(
                                                onClick = {
                                                    haptics(HyloHapticEvent.TOGGLE_OFF)
                                                    onUnstar(record)
                                                },
                                                modifier = Modifier
                                                    .size(HyloMotion.MinimumTouchTarget)
                                                    .testTag("${ChatTestTags.CHAT_STARRED_UNSTAR_PREFIX}${record.messageId}"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Star,
                                                    contentDescription = stringResource(R.string.chat_starred_remove_cd),
                                                    tint = colorScheme.tertiary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }

                                        Text(
                                            text = record.excerpt.ifBlank { record.fullMarkdown },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colorScheme.onSurface,
                                            maxLines = if (isExpanded) 1 else 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )

                                        if (!isLoaded || onOpenSession != null || isExpanded) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (!isLoaded || isExpanded) {
                                                    TextButton(
                                                        onClick = {
                                                            haptics(HyloHapticEvent.TICK)
                                                            expandedKeys[itemKey] = !isExpanded
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                        modifier = Modifier
                                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                            .testTag("${ChatTestTags.CHAT_STARRED_VIEW_COPY_PREFIX}${record.messageId}"),
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isExpanded) {
                                                                Icons.Rounded.ExpandLess
                                                            } else {
                                                                Icons.Rounded.ExpandMore
                                                            },
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = stringResource(
                                                                if (isExpanded) {
                                                                    R.string.chat_starred_hide_saved_copy
                                                                } else {
                                                                    R.string.chat_starred_view_saved_copy
                                                                },
                                                            ),
                                                            style = MaterialTheme.typography.labelMedium,
                                                        )
                                                    }
                                                }
                                                if (onOpenSession != null) {
                                                    TextButton(
                                                        onClick = {
                                                            haptics(HyloHapticEvent.TICK)
                                                            onOpenSession(record)
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                        modifier = Modifier
                                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                            .testTag("${ChatTestTags.CHAT_STARRED_OPEN_SESSION_PREFIX}${record.messageId}"),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(15.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = stringResource(R.string.chat_starred_open_session),
                                                            style = MaterialTheme.typography.labelMedium,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        AnimatedVisibility(
                                            visible = isExpanded,
                                            enter = HyloMotion.accordionEnter(),
                                            exit = HyloMotion.accordionExit(),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 4.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                HorizontalDivider(
                                                    color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                                                )
                                                MarkdownContent(
                                                    markdown = record.fullMarkdown,
                                                    keyPrefix = "starred_${record.messageId}",
                                                )
                                            }
                                        }
                                    }
                                }
                                if (canJump) {
                                    SegmentedListItem(
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onJumpToMessage?.invoke(record)
                                        },
                                        shapes = ListItemDefaults.segmentedShapes(
                                            index = index,
                                            count = favorites.size,
                                        ),
                                        colors = HyloSegmentedListDefaults.colors(),
                                        modifier = itemModifier,
                                        content = itemContent,
                                    )
                                } else {
                                    SegmentedListItem(
                                        shapes = ListItemDefaults.segmentedShapes(
                                            index = index,
                                            count = favorites.size,
                                        ),
                                        colors = HyloSegmentedListDefaults.colors(),
                                        modifier = itemModifier,
                                        content = itemContent,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
