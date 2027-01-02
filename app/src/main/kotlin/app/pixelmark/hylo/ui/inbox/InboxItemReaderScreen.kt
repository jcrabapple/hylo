@file:OptIn(ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.inbox

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColors
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonBadge
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.InboxDiffDto
import app.pixelmark.hylo.ui.chat.LocalHyloUrlOpener
import app.pixelmark.hylo.ui.chat.MarkdownContent
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

object InboxReaderTestTags {
    const val READER_ROOT = "inbox_reader_root"
    const val READER_DISCUSS_BUTTON = "inbox_reader_discuss_button"
    const val READER_STAR_BUTTON = "inbox_reader_star_button"
    const val READER_SNOOZE_BUTTON = "inbox_reader_snooze_button"
    const val READER_ARCHIVE_BUTTON = "inbox_reader_archive_button"
    const val READER_LIGHT_PAPER_TOGGLE = "inbox_reader_light_paper_toggle"
    const val READER_RAW_SOURCE_TOGGLE = "inbox_reader_raw_source_toggle"
    const val READER_DIFF_CARD = "inbox_reader_diff_card"
}

/**
 * Rich, state-hoisted Hermes Inbox item reader supporting both standalone compact screens
 * (`showBackButton = true`) and embedded wide-pane side-by-side layouts (`showBackButton = false`).
 */
@Composable
fun InboxItemReaderScreen(
    item: InboxItemEntity,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    isLoadingFullBody: Boolean = false,
    notificationProvenance: String? = null,
    profiles: List<AgentProfileEntity> = emptyList(),
    onBack: () -> Unit = {},
    onToggleStar: (InboxItemEntity) -> Unit = {},
    onSnoozeUntil: (InboxItemEntity, Double?) -> Unit = { _, _ -> },
    onToggleArchive: (InboxItemEntity) -> Unit = {},
    onToggleRead: (InboxItemEntity) -> Unit = {},
    onDiscussInChat: (InboxItemEntity) -> Unit = {},
    directActions: List<InboxItemAction> = emptyList(),
    onExecuteAction: ((InboxItemAction) -> Unit)? = null,
    onOpenJobRules: ((InboxItemEntity) -> Unit)? = null,
    onOpenExternalUrl: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val isDarkTheme = colorScheme.surface.luminance() < 0.5f
    val localUrlOpener = LocalHyloUrlOpener.current
    val resolvedUrlOpener = remember(onOpenExternalUrl, localUrlOpener, context) {
        { url: String ->
            val delegate = onOpenExternalUrl ?: localUrlOpener
            if (delegate != null) {
                delegate(url)
            } else {
                openSafeHyloUrl(context = context, rawUrl = url, openInApp = true)
            }
        }
    }

    var lightPaperOverride by rememberSaveable(item.machineId, item.remoteId) { mutableStateOf(false) }
    var showRawSource by rememberSaveable(item.machineId, item.remoteId) { mutableStateOf(false) }
    var wrapRawSource by rememberSaveable(item.machineId, item.remoteId) { mutableStateOf(true) }
    var snoozeMenuExpanded by remember { mutableStateOf(false) }
    var dockSnoozeMenuExpanded by remember { mutableStateOf(false) }
    var overflowMenuExpanded by remember { mutableStateOf(false) }

    val resolvedActions = remember(item, directActions, onExecuteAction) {
        when {
            directActions.isNotEmpty() -> directActions
            onExecuteAction != null -> InboxItemActionResolver.resolve(item)
            else -> emptyList()
        }
    }
    val primaryChatAction = remember(resolvedActions) {
        InboxItemActionResolver.primaryChatAction(resolvedActions)
    }
    val primaryKanbanAction = remember(resolvedActions) {
        InboxItemActionResolver.primaryKanbanAction(resolvedActions)
    }
    val generalChatAction = remember(resolvedActions) {
        resolvedActions.filterIsInstance<InboxItemAction.ChatWithPrompt>()
            .firstOrNull { it.isGeneralChat }
    }

    val isHtmlBody = item.bodyContentType.equals(InboxItemEntity.BODY_TYPE_HTML, ignoreCase = true)
    val isFailureOrAttention = item.attention || item.status.equals("failed", ignoreCase = true)
    val snoozedUntil = item.snoozedUntilEpochSec
    val isSnoozed = snoozedUntil != null && snoozedUntil > (System.currentTimeMillis() / 1_000.0)
    val effectiveBody = remember(item.body, item.summary) {
        item.body?.takeIf { it.isNotBlank() } ?: item.summary
    }
    val parsedDiff = remember(item.diffJson) {
        parseInboxDiffOrNull(item.diffJson)
    }
    val matchedProfile = remember(profiles, item.profileName) {
        profiles.firstOrNull { it.profileName.equals(item.profileName, ignoreCase = true) }
    }
    val badgeShape = remember(matchedProfile, item.profileName) {
        if (matchedProfile != null) {
            AgentShapeId.fromIdOrDefault(matchedProfile.shapeId)
        } else {
            AgentShapeId.defaultForProfile(item.profileName)
        }
    }
    val formattedTimestamp = remember(item.tsEpochSec) {
        formatInboxEpochTimestamp(item.tsEpochSec)
    }
    val metricsLabel = remember(item.costUsd, item.tokensIn, item.tokensOut) {
        formatInboxItemCostAndTokens(item.costUsd, item.tokensIn, item.tokensOut)
    }
    val sourceCategoryLabel = remember(item.source, item.category, item.groupLabel) {
        formatInboxSourceCategoryPill(item.source, item.category, item.groupLabel)
    }

    Surface(
        color = colorScheme.surfaceContainerLowest,
        contentColor = colorScheme.onSurface,
        modifier = modifier
            .fillMaxSize()
            .testTag(InboxReaderTestTags.READER_ROOT),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (showBackButton) {
                        IconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TAP)
                                onBack()
                            },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.inbox_cd_back_to_inbox),
                            )
                        }
                    } else {
                        Text(
                            text = sourceCategoryLabel,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onToggleStar(item)
                        },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(InboxReaderTestTags.READER_STAR_BUTTON),
                    ) {
                        Icon(
                            imageVector = if (item.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = stringResource(
                                if (item.starred) R.string.inbox_cd_remove_star else R.string.inbox_cd_star_item,
                            ),
                            tint = if (item.starred) colorScheme.primary else colorScheme.onSurfaceVariant,
                        )
                    }

                    Box {
                        IconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                snoozeMenuExpanded = true
                            },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(InboxReaderTestTags.READER_SNOOZE_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Snooze,
                                contentDescription = stringResource(
                                    if (isSnoozed) R.string.inbox_cd_change_or_clear_snooze else R.string.inbox_cd_snooze_item,
                                ),
                                tint = if (isSnoozed) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                            )
                        }
                        InboxSnoozePresetsMenu(
                            expanded = snoozeMenuExpanded,
                            isSnoozed = isSnoozed,
                            onDismiss = { snoozeMenuExpanded = false },
                            onSelectEpochSec = { targetSec ->
                                snoozeMenuExpanded = false
                                onSnoozeUntil(item, targetSec)
                            },
                        )
                    }

                    IconButton(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            onToggleArchive(item)
                        },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(InboxReaderTestTags.READER_ARCHIVE_BUTTON),
                    ) {
                        Icon(
                            imageVector = if (item.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            contentDescription = stringResource(
                                if (item.archived) R.string.inbox_cd_unarchive_item else R.string.inbox_cd_archive_item,
                            ),
                            tint = colorScheme.onSurfaceVariant,
                        )
                    }

                    Box {
                        IconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                overflowMenuExpanded = true
                            },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.inbox_cd_more_reader_options),
                                tint = colorScheme.onSurfaceVariant,
                            )
                        }
                        HyloSegmentedDropdownMenu(
                            expanded = overflowMenuExpanded,
                            onDismissRequest = { overflowMenuExpanded = false },
                        ) {
                            if (isHtmlBody && isDarkTheme) {
                                HyloSegmentedMenuItem(
                                    text = stringResource(
                                        if (lightPaperOverride) {
                                            R.string.inbox_reader_return_dark_mode
                                        } else {
                                            R.string.inbox_reader_view_light_paper
                                        },
                                    ),
                                    icon = if (lightPaperOverride) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                    onClick = {
                                        overflowMenuExpanded = false
                                        lightPaperOverride = !lightPaperOverride
                                    },
                                    modifier = Modifier.testTag(InboxReaderTestTags.READER_LIGHT_PAPER_TOGGLE),
                                )
                            }
                            HyloSegmentedMenuItem(
                                text = stringResource(
                                    if (showRawSource) R.string.inbox_reader_view_formatted else R.string.inbox_reader_view_raw_source,
                                ),
                                icon = Icons.Rounded.Code,
                                onClick = {
                                    overflowMenuExpanded = false
                                    showRawSource = !showRawSource
                                },
                                modifier = Modifier.testTag(InboxReaderTestTags.READER_RAW_SOURCE_TOGGLE),
                            )
                            if (onOpenJobRules != null) {
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.inbox_cd_job_notification_rules),
                                    icon = Icons.Rounded.Tune,
                                    onClick = {
                                        overflowMenuExpanded = false
                                        onOpenJobRules(item)
                                    },
                                )
                            }
                            if (primaryKanbanAction != null && onExecuteAction != null) {
                                HyloSegmentedMenuItem(
                                    text = primaryKanbanAction.label,
                                    icon = primaryKanbanAction.iconVector(),
                                    onClick = {
                                        overflowMenuExpanded = false
                                        onExecuteAction(primaryKanbanAction)
                                    },
                                )
                            }
                            if (generalChatAction != null && onExecuteAction != null) {
                                HyloSegmentedMenuItem(
                                    text = generalChatAction.label,
                                    icon = generalChatAction.iconVector(),
                                    onClick = {
                                        overflowMenuExpanded = false
                                        onExecuteAction(generalChatAction)
                                    },
                                )
                            }
                            HyloSegmentedMenuItem(
                                text = stringResource(R.string.inbox_reader_copy_body),
                                icon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    overflowMenuExpanded = false
                                    copyInboxTextToClipboard(
                                        context = context,
                                        label = item.title,
                                        text = effectiveBody,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.4f),
            )

            // Scrollable Reading Surface
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header metadata strip
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = item.title.ifBlank { stringResource(R.string.inbox_untitled_delivery) },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Profile badge pill
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurface,
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AgentPolygonBadge(
                                    shapeId = badgeShape,
                                    monogram = item.profileName.firstOrNull()?.toString() ?: "H",
                                    visualSize = 20.dp,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.inbox_profile_handle,
                                        item.profileName.ifBlank { stringResource(R.string.inbox_default_profile) },
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }

                        // Source / category pill
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = if (isFailureOrAttention) {
                                colorScheme.errorContainer
                            } else {
                                colorScheme.secondaryContainer
                            },
                            contentColor = if (isFailureOrAttention) {
                                colorScheme.onErrorContainer
                            } else {
                                colorScheme.onSecondaryContainer
                            },
                        ) {
                            Text(
                                text = sourceCategoryLabel,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }

                        // Tabular monospace timestamp
                        if (formattedTimestamp.isNotEmpty()) {
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = colorScheme.surfaceContainer,
                                contentColor = colorScheme.onSurfaceVariant,
                            ) {
                                Text(
                                    text = formattedTimestamp,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }

                        // Optional $cost & tokens chip
                        if (metricsLabel != null) {
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = colorScheme.surfaceContainer,
                                contentColor = colorScheme.onSurfaceVariant,
                            ) {
                                Text(
                                    text = metricsLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }

                        // Optional "Back from snooze" calm non-color-only badge
                        if (item.wokeAtEpochSec != null && !item.read) {
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Snooze,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.inbox_back_from_snooze),
                                        style = MaterialTheme.typography.labelSmallEmphasized,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        // Optional notification provenance badge
                        if (!notificationProvenance.isNullOrBlank()) {
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = colorScheme.tertiaryContainer,
                                contentColor = colorScheme.onTertiaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = notificationProvenance,
                                        style = MaterialTheme.typography.labelSmallEmphasized,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    // Snooze status banner when snoozed
                    if (isSnoozed) {
                        val snoozeText = formatInboxEpochTimestamp(item.snoozedUntilEpochSec ?: 0.0)
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            contentColor = colorScheme.onTertiaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (snoozeText.isNotEmpty()) {
                                        stringResource(R.string.inbox_reader_snoozed_until, snoozeText)
                                    } else {
                                        stringResource(R.string.inbox_reader_snoozed)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Context-aware direct action pills (Kanban card, Open PR/Link, Routine trigger, Chat)
                if (resolvedActions.isNotEmpty() && onExecuteAction != null) {
                    InboxDirectActionsStrip(
                        actions = resolvedActions,
                        onActionClick = onExecuteAction,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Collapsible "What Changed (Run Diff)" card
                if (parsedDiff != null && (parsedDiff.addedN > 0 || parsedDiff.removedN > 0 || parsedDiff.hunks.isNotEmpty())) {
                    InboxRunDiffCard(
                        diff = parsedDiff,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Body surface
                when {
                    isLoadingFullBody && item.body.isNullOrBlank() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            HyloLoadingIndicator(contentDescription = stringResource(R.string.inbox_cd_loading_item_body))
                        }
                    }

                    effectiveBody.isBlank() -> {
                        Surface(
                            shape = HyloShapeTokens.Large,
                            color = colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.inbox_reader_no_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }

                    showRawSource -> {
                        Surface(
                            shape = HyloShapeTokens.Large,
                            color = colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.inbox_reader_source_label),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = { wrapRawSource = !wrapRawSource },
                                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (wrapRawSource) R.string.inbox_reader_wrap_on else R.string.inbox_reader_wrap_off,
                                            ),
                                            style = MaterialTheme.typography.labelSmallEmphasized,
                                        )
                                    }
                                }
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                                SelectionContainer {
                                    Text(
                                        text = effectiveBody,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                        color = colorScheme.onSurface,
                                        softWrap = wrapRawSource,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (wrapRawSource) Modifier
                                                else Modifier.horizontalScroll(rememberScrollState()),
                                            )
                                            .padding(14.dp),
                                    )
                                }
                            }
                        }
                    }

                    isHtmlBody -> {
                        Surface(
                            shape = HyloShapeTokens.Large,
                            color = if (isDarkTheme && !lightPaperOverride) {
                                Color(InboxHtmlDocumentBuilder.DARK_CANVAS_ARGB)
                            } else {
                                Color(InboxHtmlDocumentBuilder.LIGHT_CANVAS_ARGB)
                            },
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            SandboxedHtmlWebView(
                                html = effectiveBody,
                                useDarkPalette = isDarkTheme,
                                lightPaperOverride = lightPaperOverride,
                                onOpenExternalUrl = resolvedUrlOpener,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                            )
                        }
                    }

                    else -> {
                        MarkdownContent(
                            markdown = effectiveBody,
                            keyPrefix = "inbox_${item.machineId}_${item.remoteId}",
                            onOpenUrl = resolvedUrlOpener,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }

            // Bottom Floating M3E Action Dock
            val floatingInset = if (showBackButton) 0.dp else LocalHyloFloatingBarInset.current
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (showBackButton) Modifier.navigationBarsPadding() else Modifier)
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 12.dp + floatingInset,
                    ),
            ) {
                Surface(
                    shape = HyloShapeTokens.ExtraLarge,
                    color = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurface,
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    border = if (isDarkTheme) {
                        BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f))
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val dockChatAction = primaryChatAction
                        val dockIsUrgent = dockChatAction?.isUrgent ?: isFailureOrAttention
                        Button(
                            onClick = {
                                haptics(HyloHapticEvent.CONFIRM)
                                if (dockChatAction != null && onExecuteAction != null) {
                                    onExecuteAction(dockChatAction)
                                } else {
                                    onDiscussInChat(item)
                                }
                            },
                            shape = HyloShapeTokens.Full,
                            colors = if (dockIsUrgent) {
                                ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.error,
                                    contentColor = colorScheme.onError,
                                )
                            } else {
                                ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary,
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(InboxReaderTestTags.READER_DISCUSS_BUTTON),
                        ) {
                            Icon(
                                imageVector = dockChatAction?.iconVector() ?: if (isFailureOrAttention) {
                                    Icons.Rounded.BugReport
                                } else {
                                    Icons.Rounded.Forum
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = dockChatAction?.label ?: stringResource(
                                    if (isFailureOrAttention) {
                                        R.string.inbox_reader_investigate_failure
                                    } else {
                                        R.string.inbox_reader_discuss_in_chat
                                    },
                                ),
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (primaryKanbanAction != null && onExecuteAction != null) {
                            IconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onExecuteAction(primaryKanbanAction)
                                },
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = primaryKanbanAction.iconVector(),
                                    contentDescription = primaryKanbanAction.label,
                                    tint = colorScheme.primary,
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onToggleRead(item)
                            },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = if (item.read) {
                                    Icons.Rounded.MarkEmailUnread
                                } else {
                                    Icons.Rounded.MarkEmailRead
                                },
                                contentDescription = stringResource(
                                    if (item.read) R.string.inbox_action_mark_unread else R.string.inbox_action_mark_read,
                                ),
                                tint = colorScheme.onSurfaceVariant,
                            )
                        }

                        Box {
                            IconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    dockSnoozeMenuExpanded = true
                                },
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Snooze,
                                    contentDescription = stringResource(R.string.inbox_action_snooze),
                                    tint = if (isSnoozed) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                                )
                            }
                            InboxSnoozePresetsMenu(
                                expanded = dockSnoozeMenuExpanded,
                                isSnoozed = isSnoozed,
                                onDismiss = { dockSnoozeMenuExpanded = false },
                                onSelectEpochSec = { targetSec ->
                                    dockSnoozeMenuExpanded = false
                                    onSnoozeUntil(item, targetSec)
                                },
                            )
                        }

                        IconButton(
                            onClick = {
                                haptics(HyloHapticEvent.CONFIRM)
                                onToggleArchive(item)
                            },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = if (item.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                contentDescription = stringResource(
                                    if (item.archived) R.string.inbox_action_unarchive else R.string.inbox_action_archive,
                                ),
                                tint = colorScheme.onSurfaceVariant,
                            )
                        }

                        if (onOpenJobRules != null) {
                            IconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onOpenJobRules(item)
                                },
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.inbox_cd_job_notification_rules),
                                    tint = colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun InboxSnoozePresetsMenu(
    expanded: Boolean,
    isSnoozed: Boolean,
    onDismiss: () -> Unit,
    onSelectEpochSec: (Double?) -> Unit,
) {
    HyloSegmentedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        HyloSegmentedMenuItem(
            text = stringResource(R.string.inbox_snooze_1h),
            icon = Icons.Rounded.Schedule,
            onClick = { onSelectEpochSec(computeSnoozeOneHourEpochSec()) },
        )
        HyloSegmentedMenuItem(
            text = stringResource(R.string.inbox_snooze_3h),
            icon = Icons.Rounded.Schedule,
            onClick = { onSelectEpochSec(computeSnoozeThreeHoursEpochSec()) },
        )
        HyloSegmentedMenuItem(
            text = stringResource(R.string.inbox_snooze_tomorrow_9am),
            icon = Icons.Rounded.Snooze,
            onClick = { onSelectEpochSec(computeSnoozeTomorrowNineAmEpochSec()) },
        )
        HyloSegmentedMenuItem(
            text = stringResource(R.string.inbox_snooze_3d_9am),
            icon = Icons.Rounded.Snooze,
            onClick = { onSelectEpochSec(computeSnoozeInThreeDaysNineAmEpochSec()) },
        )
        HyloSegmentedMenuItem(
            text = stringResource(R.string.inbox_snooze_next_monday_9am),
            icon = Icons.Rounded.Snooze,
            onClick = { onSelectEpochSec(computeSnoozeNextMondayNineAmEpochSec()) },
        )
        if (isSnoozed) {
            HyloSegmentedMenuItem(
                text = stringResource(R.string.inbox_snooze_clear),
                icon = Icons.Rounded.Close,
                isDestructive = true,
                onClick = { onSelectEpochSec(null) },
            )
        }
    }
}

@Composable
private fun InboxRunDiffCard(
    diff: InboxDiffDto,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val semanticColors = LocalHyloSemanticColors.current
    val calmerMotion = LocalHyloCalmerMotion.current
    var expanded by rememberSaveable(diff.addedN, diff.removedN, diff.hunks.size) { mutableStateOf(false) }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "diff_card_chevron",
    )

    val addedBg = semanticColors.diffAddedContainer
    val addedFg = semanticColors.onDiffAddedContainer
    val removedBg = semanticColors.diffRemovedContainer
    val removedFg = semanticColors.onDiffRemovedContainer

    Surface(
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier.testTag(InboxReaderTestTags.READER_DIFF_CARD),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val diffStateDesc = stringResource(
                if (expanded) R.string.inbox_state_expanded else R.string.inbox_state_collapsed,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(HyloShapeTokens.LargeIncreased)
                    .clickable(role = Role.Button) {
                        haptics(HyloHapticEvent.TICK)
                        expanded = !expanded
                    }
                    .semantics {
                        stateDescription = diffStateDesc
                    }
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.inbox_diff_what_changed),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = addedBg,
                        contentColor = addedFg,
                    ) {
                        Text(
                            text = stringResource(R.string.inbox_diff_added_count, diff.addedN),
                            style = MaterialTheme.typography.labelSmallEmphasized.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = removedBg,
                        contentColor = removedFg,
                    ) {
                        Text(
                            text = stringResource(R.string.inbox_diff_removed_count, diff.removedN),
                            style = MaterialTheme.typography.labelSmallEmphasized.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.inbox_cd_collapse_run_diff else R.string.inbox_cd_expand_run_diff,
                    ),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(if (calmerMotion) (if (expanded) 180f else 0f) else chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeIn(animationSpec = HyloMotion.effectsFast()),
                exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeOut(animationSpec = HyloMotion.effectsFast()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        .clip(HyloShapeTokens.Medium)
                        .background(colorScheme.surfaceContainer)
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val monoStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = HyloMonoFontFamily,
                        fontFeatureSettings = "tnum",
                    )
                    diff.hunks.forEachIndexed { hunkIdx, hunk ->
                        if (hunkIdx > 0) {
                            Text(
                                text = "···",
                                style = monoStyle,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            )
                        }
                        hunk.before.forEach { line ->
                            Text(
                                text = "  $line",
                                style = monoStyle,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 1.dp),
                            )
                        }
                        hunk.removed.forEach { line ->
                            Text(
                                text = "- $line",
                                style = monoStyle,
                                color = removedFg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(removedBg)
                                    .padding(horizontal = 10.dp, vertical = 1.dp),
                            )
                        }
                        hunk.added.forEach { line ->
                            Text(
                                text = "+ $line",
                                style = monoStyle,
                                color = addedFg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(addedBg)
                                    .padding(horizontal = 10.dp, vertical = 1.dp),
                            )
                        }
                        hunk.after.forEach { line ->
                            Text(
                                text = "  $line",
                                style = monoStyle,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (diff.moreHunks > 0) {
                        Text(
                            text = pluralStringResource(R.plurals.inbox_diff_more_hunks, diff.moreHunks, diff.moreHunks),
                            style = monoStyle,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

internal fun parseInboxDiffOrNull(diffJson: String?): InboxDiffDto? {
    if (diffJson.isNullOrBlank()) return null
    return runCatching {
        HermesInboxJson.decodeFromString(InboxDiffDto.serializer(), diffJson)
    }.getOrNull()
}

internal fun formatInboxEpochTimestamp(
    epochSec: Double,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (epochSec <= 0.0 || !epochSec.isFinite()) return ""
    val instant = Instant.ofEpochMilli((epochSec * 1000.0).toLong())
    val zoned = instant.atZone(zoneId)
    val now = ZonedDateTime.now(zoneId)
    val pattern = when {
        zoned.toLocalDate() == now.toLocalDate() -> "HH:mm"
        zoned.year == now.year -> "MMM d, HH:mm"
        else -> "yyyy-MM-dd HH:mm"
    }
    return zoned.format(DateTimeFormatter.ofPattern(pattern, Locale.US))
}

internal fun formatInboxItemCostAndTokens(
    costUsd: Double?,
    tokensIn: Long?,
    tokensOut: Long?,
): String? {
    val parts = mutableListOf<String>()
    if (costUsd != null && costUsd > 0.0 && costUsd.isFinite()) {
        val formattedCost = if (costUsd < 0.01) {
            String.format(Locale.US, "$%.4f", costUsd)
        } else {
            String.format(Locale.US, "$%.3f", costUsd)
        }
        parts += formattedCost
    }
    val totalTokens = (tokensIn ?: 0L) + (tokensOut ?: 0L)
    if (totalTokens > 0L) {
        val formattedTokens = when {
            totalTokens >= 1_000_000L -> String.format(Locale.US, "%.1fM tok", totalTokens / 1_000_000.0)
            totalTokens >= 1_000L -> String.format(Locale.US, "%.1fk tok", totalTokens / 1_000.0)
            else -> "$totalTokens tok"
        }
        parts += formattedTokens
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

internal fun formatInboxSourceCategoryPill(
    source: String,
    category: String,
    groupLabel: String,
): String {
    val cleanCategory = category.trim().lowercase(Locale.US)
    val cleanSource = source.trim().lowercase(Locale.US)
    val cleanGroup = groupLabel.trim()

    fun pretty(raw: String): String = when (raw) {
        "digest", "digests", "delivery" -> "Digest"
        "report", "reports" -> "Report"
        "briefing", "briefings" -> "Briefing"
        "kanban" -> "Kanban"
        "artifact", "artifacts", "file", "files" -> "Files"
        "cron", "routine", "routines", "scheduler" -> "Routine"
        "alert", "alerts" -> "Alert"
        "note", "notes" -> "Note"
        "delegation" -> "Delegation"
        "process" -> "Process"
        else -> raw.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    return when {
        cleanCategory.isNotEmpty() && cleanCategory != "delivery" -> pretty(cleanCategory)
        cleanSource.isNotEmpty() -> pretty(cleanSource)
        cleanGroup.isNotEmpty() -> cleanGroup
        else -> "Inbox"
    }
}

internal fun computeSnoozeOneHourEpochSec(
    zoneId: ZoneId = ZoneId.systemDefault(),
    now: ZonedDateTime = ZonedDateTime.now(zoneId),
): Double = (now.toInstant().toEpochMilli() / 1000.0) + 3_600.0

internal fun computeSnoozeThreeHoursEpochSec(
    zoneId: ZoneId = ZoneId.systemDefault(),
    now: ZonedDateTime = ZonedDateTime.now(zoneId),
): Double = (now.toInstant().toEpochMilli() / 1000.0) + 10_800.0

internal fun computeSnoozeTomorrowNineAmEpochSec(
    zoneId: ZoneId = ZoneId.systemDefault(),
    now: ZonedDateTime = ZonedDateTime.now(zoneId),
): Double = now
    .toLocalDate()
    .plusDays(1)
    .atTime(9, 0)
    .atZone(zoneId)
    .toEpochSecond()
    .toDouble()

internal fun computeSnoozeInThreeDaysNineAmEpochSec(
    zoneId: ZoneId = ZoneId.systemDefault(),
    now: ZonedDateTime = ZonedDateTime.now(zoneId),
): Double = now
    .toLocalDate()
    .plusDays(3)
    .atTime(9, 0)
    .atZone(zoneId)
    .toEpochSecond()
    .toDouble()

internal fun computeSnoozeNextMondayNineAmEpochSec(
    zoneId: ZoneId = ZoneId.systemDefault(),
    now: ZonedDateTime = ZonedDateTime.now(zoneId),
): Double = now
    .toLocalDate()
    .with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    .atTime(9, 0)
    .atZone(zoneId)
    .toEpochSecond()
    .toDouble()

private fun copyInboxTextToClipboard(
    context: Context,
    label: String,
    text: String,
) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}
