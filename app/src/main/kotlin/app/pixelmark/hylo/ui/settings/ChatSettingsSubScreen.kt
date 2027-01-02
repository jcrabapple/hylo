@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.settings

import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.host.HostControlTestTags

import androidx.activity.BackEventCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.ChatReadingTypography
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.ReadingFontFamily
import app.pixelmark.hylo.core.database.prefs.ReadingLineSpacing
import app.pixelmark.hylo.core.database.prefs.ReadingParagraphSpacing
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.ui.chat.MarkdownContent
import app.pixelmark.hylo.ui.chat.resolveReadingMetrics
import app.pixelmark.hylo.ui.common.LocalUserProfile
import app.pixelmark.hylo.ui.common.UserProfileAvatar
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun ChatSettingsSubScreen(
    preferences: UserPreferences,
    onAction: (ChatSettingsAction) -> Unit,
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val detailScale = if (calmerMotion) 1f else 1f - 0.06f * categoryBackProgress
    val detailCornerDp = if (calmerMotion) 0.dp else (24f * categoryBackProgress).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!calmerMotion && categoryBackProgress > 0f) {
                    val direction = if (categoryBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    translationX = direction * size.width * 0.08f * categoryBackProgress
                    scaleX = detailScale
                    scaleY = detailScale
                    shape = RoundedCornerShape(detailCornerDp)
                    clip = true
                }
            },
    ) {
        Surface(
            color = colorScheme.surface,
            contentColor = colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(HostControlTestTags.CONFIG_CATEGORY_BACK),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to settings categories",
                        tint = colorScheme.onSurface,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(HyloShapeTokens.Medium)
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Chat",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Style, typography, streaming & display defaults",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.CHAT_SETTINGS_SCREEN),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = 16.dp + LocalHyloFloatingBarInset.current,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "chat_style_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "CHAT STYLE",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ChatStylePreviewCard(
                            title = "Standard",
                            selected = preferences.chatStyle == ChatStyle.STANDARD,
                            showAssistantBubbles = false,
                            onClick = {
                                haptics(HyloHapticEvent.TOGGLE_ON)
                                onAction(ChatSettingsAction.SetChatStyle(ChatStyle.STANDARD))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(HostControlTestTags.CHAT_STYLE_STANDARD_CARD),
                        )
                        ChatStylePreviewCard(
                            title = "Bubbles",
                            selected = preferences.chatStyle == ChatStyle.BUBBLES,
                            showAssistantBubbles = true,
                            onClick = {
                                haptics(HyloHapticEvent.TOGGLE_ON)
                                onAction(ChatSettingsAction.SetChatStyle(ChatStyle.BUBBLES))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(HostControlTestTags.CHAT_STYLE_BUBBLES_CARD),
                        )
                    }
                    Text(
                        text = "Choose how messages appear in all your conversations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item(key = "chat_reading_typography_section") {
                val typography = preferences.readingTypography
                val previewMetrics = resolveReadingMetrics(typography)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ChatSectionLabel(
                            title = "READING & TYPOGRAPHY",
                            icon = Icons.Rounded.FormatSize,
                        )
                        TextButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onAction(ChatSettingsAction.ResetReadingTypography)
                            },
                            enabled = !typography.isDefault,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(HostControlTestTags.CHAT_READING_RESET_BUTTON),
                        ) {
                            Text("Reset")
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(HostControlTestTags.CHAT_READING_PREVIEW_CARD),
                    ) {
                        Box(modifier = Modifier.padding(14.dp)) {
                            MarkdownContent(
                                markdown = READING_PREVIEW_SAMPLE,
                                keyPrefix = "settings_reading_preview",
                                readingTypography = typography,
                            )
                        }
                    }

                    HyloSegmentedListGroup {
                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 7),
                            colors = HyloSegmentedListDefaults.colors(),
                            modifier = Modifier.hyloSegmentedListItem(index = 0, count = 7),
                        ) {
                            ReadingChoiceRow(
                                label = "Body font",
                                options = ReadingFontFamily.entries.map { family ->
                                    ReadingOption(
                                        label = family.label,
                                        selected = typography.fontFamily == family,
                                        testTag = "${HostControlTestTags.CHAT_READING_FONT_PREFIX}${family.name}",
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onAction(ChatSettingsAction.SetReadingFontFamily(family))
                                        },
                                    )
                                },
                            )
                        }

                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index = 1, count = 7),
                            colors = HyloSegmentedListDefaults.colors(),
                            modifier = Modifier.hyloSegmentedListItem(index = 1, count = 7),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Text size",
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%d%% · %.1fsp",
                                            typography.textScalePercent,
                                            previewMetrics.bodySizeSp,
                                        ),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = HyloMonoFontFamily,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = typography.textScalePercent.toFloat(),
                                    onValueChange = { rawValue ->
                                        val snapped = (((rawValue / 5f).roundToInt()) * 5).coerceIn(
                                            ChatReadingTypography.MIN_TEXT_SCALE_PERCENT,
                                            ChatReadingTypography.MAX_TEXT_SCALE_PERCENT,
                                        )
                                        if (snapped != typography.textScalePercent) {
                                            onAction(ChatSettingsAction.SetReadingTextScalePercent(snapped))
                                        }
                                    },
                                    valueRange = ChatReadingTypography.MIN_TEXT_SCALE_PERCENT.toFloat()..
                                        ChatReadingTypography.MAX_TEXT_SCALE_PERCENT.toFloat(),
                                    steps = 9,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics {
                                            contentDescription = "Text size ${typography.textScalePercent}%"
                                        }
                                        .testTag(HostControlTestTags.CHAT_READING_TEXT_SCALE_SLIDER),
                                )
                            }
                        }

                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index = 2, count = 7),
                            colors = HyloSegmentedListDefaults.colors(),
                            modifier = Modifier.hyloSegmentedListItem(index = 2, count = 7),
                        ) {
                            ReadingChoiceRow(
                                label = "Line spacing",
                                options = ReadingLineSpacing.entries.map { spacing ->
                                    ReadingOption(
                                        label = spacing.label,
                                        selected = typography.lineSpacing == spacing,
                                        testTag = "${HostControlTestTags.CHAT_READING_LINE_SPACING_PREFIX}${spacing.name}",
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onAction(ChatSettingsAction.SetReadingLineSpacing(spacing))
                                        },
                                    )
                                },
                            )
                        }

                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index = 3, count = 7),
                            colors = HyloSegmentedListDefaults.colors(),
                            modifier = Modifier.hyloSegmentedListItem(index = 3, count = 7),
                        ) {
                            ReadingChoiceRow(
                                label = "Paragraph gap",
                                options = ReadingParagraphSpacing.entries.map { gap ->
                                    ReadingOption(
                                        label = gap.label,
                                        selected = typography.paragraphSpacing == gap,
                                        testTag = "${HostControlTestTags.CHAT_READING_PARAGRAPH_SPACING_PREFIX}${gap.name}",
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onAction(ChatSettingsAction.SetReadingParagraphSpacing(gap))
                                        },
                                    )
                                },
                            )
                        }

                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index = 4, count = 7),
                            colors = HyloSegmentedListDefaults.colors(),
                            modifier = Modifier.hyloSegmentedListItem(index = 4, count = 7),
                        ) {
                            ReadingChoiceRow(
                                label = "Code size",
                                options = listOf(85, 100, 115).map { pct ->
                                    ReadingOption(
                                        label = "$pct%",
                                        selected = typography.codeScalePercent == pct,
                                        testTag = "${HostControlTestTags.CHAT_READING_CODE_SIZE_PREFIX}$pct",
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onAction(ChatSettingsAction.SetReadingCodeScalePercent(pct))
                                        },
                                    )
                                },
                            )
                        }

                        ChatSettingsSwitchRow(
                            icon = Icons.AutoMirrored.Rounded.WrapText,
                            title = "Wrap long code lines",
                            subtitle = "Wraps fenced code blocks instead of horizontal scrolling by default.",
                            checked = typography.wrapCodeLines,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetReadingWrapCodeLines(next))
                            },
                            index = 5,
                            count = 7,
                            testTag = HostControlTestTags.CHAT_READING_WRAP_CODE_SWITCH,
                        )

                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.SpaceBar,
                            title = "Wide text spacing",
                            subtitle = "Increases letter spacing (WCAG 1.4.12) while keeping code intact.",
                            checked = typography.wideTextSpacing,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetReadingWideTextSpacing(next))
                            },
                            index = 6,
                            count = 7,
                            testTag = HostControlTestTags.CHAT_READING_WIDE_SPACING_SWITCH,
                        )
                    }
                }
            }

            item(key = "chat_continuity_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("CONTINUITY")
                    HyloSegmentedListGroup {
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.History,
                            title = "Resume last chat",
                            subtitle = "Reopen your most recent conversation when launching Hylo.",
                            checked = preferences.resumeLastChatEnabled,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetResumeLastChat(next))
                            },
                            index = 0,
                            count = 2,
                            testTag = HostControlTestTags.CHAT_RESUME_LAST_CHAT_SWITCH,
                        )
                        SegmentedListItem(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onAction(ChatSettingsAction.OpenQuickPhrases)
                            },
                            shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                            colors = HyloSegmentedListDefaults.colors(),
                            leadingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(HyloShapeTokens.Medium)
                                        .background(colorScheme.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = "Manage composer snippets and single-turn instruction cards.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                )
                            },
                            modifier = Modifier
                                .hyloSegmentedListItem(index = 1, count = 2, minHeight = 60.dp)
                                .testTag(HostControlTestTags.CHAT_QUICK_PHRASES_ROW),
                        ) {
                            Text(
                                text = "Quick phrases",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            item(key = "chat_keyboard_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("KEYBOARD")
                    HyloSegmentedListGroup {
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.KeyboardHide,
                            title = "Dismiss keyboard after sending",
                            subtitle = "Off keeps the keyboard ready for your next message.",
                            checked = preferences.dismissKeyboardOnSend,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetDismissKeyboardOnSend(next))
                            },
                            index = 0,
                            count = 1,
                            testTag = HostControlTestTags.CHAT_DISMISS_KEYBOARD_SWITCH,
                        )
                    }
                }
            }

            item(key = "chat_header_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("HEADER")
                    HyloSegmentedListGroup {
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Workspace location",
                            subtitle = "Shows the folder each chat works in under the agent's name. Off shows the chat's project, when it has one.",
                            checked = preferences.showWorkspaceLocationInHeader,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetShowWorkspaceLocationInHeader(next))
                            },
                            index = 0,
                            count = 2,
                            testTag = HostControlTestTags.CHAT_WORKSPACE_LOCATION_SWITCH,
                        )
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.History,
                            title = "Conversation minimap",
                            subtitle = "Show a drag-to-scrub jump rail on long chats (10+ turns).",
                            checked = preferences.showConversationMinimap,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetShowConversationMinimap(next))
                            },
                            index = 1,
                            count = 2,
                            testTag = HostControlTestTags.CHAT_MINIMAP_SWITCH,
                        )
                    }
                }
            }

            item(key = "chat_replies_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("REPLIES")
                    HyloSegmentedListGroup {
                        ChatSettingsSwitchRow(
                            icon = Icons.AutoMirrored.Rounded.Notes,
                            title = "Stream replies",
                            subtitle = "Shows each reply as Hermes writes it. Off shows the whole reply once it's finished.",
                            checked = preferences.streamReplies,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetStreamReplies(next))
                            },
                            index = 0,
                            count = 1,
                            testTag = HostControlTestTags.CHAT_STREAM_REPLIES_SWITCH,
                        )
                    }
                }
            }

            item(key = "chat_in_new_chats_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel(
                        title = "IN NEW CHATS",
                        icon = Icons.Rounded.Visibility,
                    )
                    HyloSegmentedListGroup {
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.Build,
                            title = "Tool calls",
                            subtitle = "Shows the tools Hermes uses between messages.",
                            checked = preferences.defaultShowToolCalls,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetDefaultShowToolCalls(next))
                            },
                            index = 0,
                            count = 5,
                            testTag = HostControlTestTags.CHAT_DEFAULT_TOOLS_SWITCH,
                        )
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.Psychology,
                            title = "Thinking",
                            subtitle = "Shows the model's reasoning before it answers, when provided.",
                            checked = preferences.defaultShowThinking,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetDefaultShowThinking(next))
                            },
                            index = 1,
                            count = 5,
                            testTag = HostControlTestTags.CHAT_DEFAULT_THINKING_SWITCH,
                        )
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.UnfoldLess,
                            title = "Fold finished turns",
                            subtitle = "Collapses tool calls and thinking into one row once Hermes has answered.",
                            checked = preferences.defaultFoldFinishedTurns,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetDefaultFoldFinishedTurns(next))
                            },
                            index = 2,
                            count = 5,
                            testTag = HostControlTestTags.CHAT_DEFAULT_FOLD_SWITCH,
                        )
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.Link,
                            title = "Link previews",
                            subtitle = "Shows a preview card for each web page a reply links to.",
                            checked = preferences.linkPreviewsEnabled,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetDefaultLinkPreviews(next))
                            },
                            index = 3,
                            count = 5,
                            testTag = HostControlTestTags.CHAT_DEFAULT_LINKS_SWITCH,
                        )
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Memory updates",
                            subtitle = "Shows a note when Hermes updates its memory or skills after a turn.",
                            checked = preferences.defaultShowMemoryUpdates,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetDefaultShowMemoryUpdates(next))
                            },
                            index = 4,
                            count = 5,
                            testTag = HostControlTestTags.CHAT_DEFAULT_MEMORY_SWITCH,
                        )
                    }
                    Text(
                        text = "Each chat can change these in its own settings. Chats you already changed keep their choice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item(key = "chat_links_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("LINKS")
                    HyloSegmentedListGroup {
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.OpenInBrowser,
                            title = "Open links in Hylo",
                            subtitle = "Off opens web pages in your default browser.",
                            checked = preferences.openLinksInApp,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetOpenLinksInApp(next))
                            },
                            index = 0,
                            count = 1,
                            testTag = HostControlTestTags.CHAT_OPEN_LINKS_IN_APP_SWITCH,
                        )
                    }
                }
            }

            item(key = "chat_activity_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel("ACTIVITY")
                    HyloSegmentedListGroup {
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Activity emoji",
                            subtitle = "Show an emoji in a group chat's header for what its agents are doing.",
                            checked = preferences.showRoomActivityEmoji,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetShowRoomActivityEmoji(next))
                            },
                            index = 0,
                            count = 1,
                            testTag = HostControlTestTags.CHAT_ROOM_ACTIVITY_EMOJI_SWITCH,
                        )
                    }
                }
            }

            item(key = "chat_voice_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatSectionLabel(
                        title = "VOICE & READ ALOUD",
                        icon = Icons.Rounded.RecordVoiceOver,
                    )
                    HyloSegmentedListGroup {
                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                            colors = HyloSegmentedListDefaults.colors(),
                            modifier = Modifier.hyloSegmentedListItem(index = 0, count = 2),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Speech rate",
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = "Speed used when reading assistant replies aloud on this phone.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    listOf(
                                        0.75f to "0.75x",
                                        1.0f to "1.0x",
                                        1.25f to "1.25x",
                                        1.5f to "1.5x",
                                        1.75f to "1.75x",
                                    ).forEach { (rate, label) ->
                                        val selected = kotlin.math.abs(preferences.ttsSpeechRate - rate) < 0.05f
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                haptics(HyloHapticEvent.TICK)
                                                onAction(ChatSettingsAction.SetTtsSpeechRate(rate))
                                            },
                                            label = { Text(label) },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                .testTag("${HostControlTestTags.CHAT_VOICE_RATE_PREFIX}$label"),
                                        )
                                    }
                                }
                            }
                        }
                        ChatSettingsSwitchRow(
                            icon = Icons.Rounded.Mic,
                            title = "Stop read aloud when dictating",
                            subtitle = "Automatically pauses spoken replies when voice dictation starts listening.",
                            checked = preferences.ttsAutoStopOnDictation,
                            onCheckedChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onAction(ChatSettingsAction.SetTtsAutoStopOnDictation(next))
                            },
                            index = 1,
                            count = 2,
                            testTag = HostControlTestTags.CHAT_VOICE_AUTO_STOP_SWITCH,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatSectionLabel(
    title: String,
    icon: ImageVector? = null,
) {
    Row(
        modifier = Modifier.padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ChatStylePreviewCard(
    title: String,
    selected: Boolean,
    showAssistantBubbles: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val borderColor = if (selected) colorScheme.primary else colorScheme.outlineVariant
    val containerColor = if (selected) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLow

    Surface(
        shape = HyloShapeTokens.LargeIncreased,
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = HyloShapeTokens.Small,
                color = colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val userPreviewShape = RoundedCornerShape(
                        topStart = HyloShapeTokens.ExtraSmallRadius,
                        topEnd = HyloShapeTokens.SmallRadius,
                        bottomEnd = HyloShapeTokens.SmallRadius,
                        bottomStart = HyloShapeTokens.ExtraSmallRadius,
                    )
                    val primaryAccent = colorScheme.primary
                    Surface(
                        shape = userPreviewShape,
                        color = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawWithContent {
                                    drawContent()
                                    val railPx = 2.5.dp.toPx()
                                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - railPx else 0f
                                    drawRect(
                                        color = primaryAccent,
                                        topLeft = Offset(x, 0f),
                                        size = Size(railPx, size.height),
                                    )
                                },
                        ) {
                            val userProfile = LocalUserProfile.current
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                UserProfileAvatar(
                                    avatarFilePath = userProfile.avatarFilePath,
                                    size = 13.dp,
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary,
                                )
                                Text(
                                    text = "${userProfile.resolvedDisplayName} · Sounds good!",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    PreviewAssistantMessageLine(
                        text = "Your day is all planned.",
                        asBubble = showAssistantBubbles,
                    )
                    PreviewAssistantMessageLine(
                        text = "I'll take care of it.",
                        asBubble = showAssistantBubbles,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                )
                Icon(
                    imageVector = if (selected) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.RadioButtonUnchecked
                    },
                    contentDescription = if (selected) "$title selected" else "$title not selected",
                    tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun PreviewAssistantMessageLine(
    text: String,
    asBubble: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    if (asBubble) {
        Surface(
            shape = HyloShapeTokens.Small,
            color = colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 1.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ChatSettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
    testTag: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(HyloShapeTokens.Medium)
                    .background(colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
            )
        },
        modifier = Modifier
            .hyloSegmentedListItem(
                index = index,
                count = count,
                minHeight = 60.dp,
            )
            .testTag(testTag),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = colorScheme.onSurface,
        )
    }
}

private data class ReadingOption(
    val label: String,
    val selected: Boolean,
    val testTag: String,
    val onClick: () -> Unit,
)

@Composable
private fun ReadingChoiceRow(
    label: String,
    options: List<ReadingOption>,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                val containerColor = if (option.selected) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHigh
                }
                val contentColor = if (option.selected) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurfaceVariant
                }
                val border = if (option.selected) {
                    BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f))
                } else {
                    BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = containerColor,
                    contentColor = contentColor,
                    border = border,
                    onClick = option.onClick,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .semantics {
                            selected = option.selected
                        }
                        .testTag(option.testTag),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (option.selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private val READING_PREVIEW_SAMPLE = """
    ### Daily briefing
    Focused **editorial** spacing with `config.yaml` tokens and [spec links](https://example.com).
    - Compact list grouping
    - Clear section rhythm
    ```bash
    hermes gateway status --verbose
    ```
""".trimIndent()
