@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.ChatDraftsRepository
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.QuickPhraseKind
import app.pixelmark.hylo.core.database.prefs.QuickPhrasesRepository
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import java.util.UUID

private enum class QuickPhraseFilter(val label: String) {
    ALL("All"),
    INSTRUCTION("Instructions"),
    SNIPPET("Snippets"),
}

/**
 * Reusable M3E bottom sheet for both composer application (`onSelectPhrase != null`) and
 * Settings management (`onSelectPhrase == null`) of `QuickPhrase` snippets and single-turn
 * instruction cards.
 */
@Composable
fun QuickPhrasesSheet(
    phrases: List<QuickPhrase>,
    onSelectPhrase: ((QuickPhrase) -> Unit)?,
    onSavePhrase: (QuickPhrase) -> Unit,
    onDeletePhrase: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onMovePhrase: (id: String, moveUp: Boolean) -> Unit,
    onDismiss: () -> Unit,
    armedInstructionId: String? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
    )
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    var selectedFilter by remember { mutableStateOf(QuickPhraseFilter.ALL) }
    var editingPhrase by remember { mutableStateOf<QuickPhrase?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val filteredPhrases = remember(phrases, selectedFilter) {
        when (selectedFilter) {
            QuickPhraseFilter.ALL -> phrases
            QuickPhraseFilter.INSTRUCTION -> phrases.filter { it.kind == QuickPhraseKind.INSTRUCTION }
            QuickPhraseFilter.SNIPPET -> phrases.filter { it.kind == QuickPhraseKind.SNIPPET }
        }
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag(ChatTestTags.CHAT_QUICK_PHRASES_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showCreateDialog || editingPhrase != null) {
                QuickPhraseEditorContent(
                    existing = editingPhrase,
                    onSave = { saved ->
                        onSavePhrase(saved)
                        showCreateDialog = false
                        editingPhrase = null
                    },
                    onDismiss = {
                        showCreateDialog = false
                        editingPhrase = null
                    },
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Quick phrases",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = if (onSelectPhrase != null) {
                                "Insert a snippet or arm a single-turn instruction"
                            } else {
                                "Manage reusable snippets and instruction cards (${phrases.size}/${QuickPhrasesRepository.MAX_PHRASES})"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            showCreateDialog = true
                        },
                        enabled = phrases.size < QuickPhrasesRepository.MAX_PHRASES,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_QUICK_PHRASE_ADD_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New card")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickPhraseFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                selectedFilter = filter
                            },
                            label = { Text(filter.label) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${ChatTestTags.CHAT_QUICK_PHRASE_FILTER_PREFIX}${filter.name}"),
                        )
                    }
                }

                if (filteredPhrases.isEmpty()) {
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
                                text = if (phrases.isEmpty()) {
                                    "No quick phrases yet"
                                } else {
                                    "No ${selectedFilter.label.lowercase()} yet"
                                },
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = "Tap New card to save a prompt snippet or single-turn instruction.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "quick_phrases_group") {
                            val pinnedGroup = filteredPhrases.filter { it.isPinned }
                            val unpinnedGroup = filteredPhrases.filterNot { it.isPinned }
                            HyloSegmentedListGroup {
                                filteredPhrases.forEachIndexed { index, phrase ->
                                    val group = if (phrase.isPinned) pinnedGroup else unpinnedGroup
                                    val groupIdx = group.indexOfFirst { it.id == phrase.id }
                                    val isSelectedInstruction = armedInstructionId == phrase.id &&
                                        phrase.kind == QuickPhraseKind.INSTRUCTION
                                    QuickPhraseRow(
                                        phrase = phrase,
                                        isArmed = isSelectedInstruction,
                                        canMoveUp = groupIdx > 0,
                                        canMoveDown = groupIdx in 0 until group.lastIndex,
                                        index = index,
                                        count = filteredPhrases.size,
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            if (onSelectPhrase != null) {
                                                onSelectPhrase(phrase)
                                            } else {
                                                editingPhrase = phrase
                                            }
                                        },
                                        onTogglePin = { onTogglePin(phrase.id) },
                                        onMoveUp = { onMovePhrase(phrase.id, true) },
                                        onMoveDown = { onMovePhrase(phrase.id, false) },
                                        onEdit = { editingPhrase = phrase },
                                        onDelete = { onDeletePhrase(phrase.id) },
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

@Composable
private fun QuickPhraseRow(
    phrase: QuickPhrase,
    isArmed: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }
    val isInstruction = phrase.kind == QuickPhraseKind.INSTRUCTION

    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        leadingContent = {
            Icon(
                imageVector = if (isInstruction) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.TextSnippet,
                contentDescription = null,
                tint = if (isArmed || isInstruction) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        supportingContent = {
            Text(
                text = phrase.content,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Options for ${phrase.title}",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
                HyloSegmentedDropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    HyloSegmentedMenuItem(
                        text = if (phrase.isPinned) "Unpin" else "Pin to top",
                        icon = Icons.Rounded.PushPin,
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        },
                    )
                    if (canMoveUp) {
                        HyloSegmentedMenuItem(
                            text = "Move up",
                            icon = Icons.Rounded.ArrowUpward,
                            onClick = {
                                menuExpanded = false
                                onMoveUp()
                            },
                        )
                    }
                    if (canMoveDown) {
                        HyloSegmentedMenuItem(
                            text = "Move down",
                            icon = Icons.Rounded.ArrowDownward,
                            onClick = {
                                menuExpanded = false
                                onMoveDown()
                            },
                        )
                    }
                    HyloSegmentedMenuItem(
                        text = "Edit",
                        icon = Icons.Rounded.Edit,
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Delete",
                        icon = Icons.Rounded.DeleteOutline,
                        isDestructive = true,
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        },
        modifier = Modifier
            .hyloSegmentedListItem(
                index = index,
                count = count,
                minHeight = 64.dp,
            )
            .testTag("${ChatTestTags.CHAT_QUICK_PHRASE_ROW_PREFIX}${phrase.id}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = phrase.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Surface(
                shape = HyloShapeTokens.ExtraSmall,
                color = if (isInstruction) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHighest
                },
                contentColor = if (isInstruction) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurfaceVariant
                },
            ) {
                Text(
                    text = if (isArmed) "Active" else if (isInstruction) "Instruction" else "Snippet",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (phrase.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = "Pinned",
                    tint = colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickPhraseEditorContent(
    existing: QuickPhrase?,
    onSave: (QuickPhrase) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var content by remember(existing) { mutableStateOf(existing?.content.orEmpty()) }
    var kind by remember(existing) { mutableStateOf(existing?.kind ?: QuickPhraseKind.INSTRUCTION) }
    val byteCount = content.trim().toByteArray(Charsets.UTF_8).size
    val canSave = title.isNotBlank() && content.isNotBlank()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = if (existing == null) "New quick phrase" else "Edit quick phrase",
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = kind == QuickPhraseKind.INSTRUCTION,
                onClick = { kind = QuickPhraseKind.INSTRUCTION },
                label = { Text("Instruction") },
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            )
            FilterChip(
                selected = kind == QuickPhraseKind.SNIPPET,
                onClick = { kind = QuickPhraseKind.SNIPPET },
                label = { Text("Snippet") },
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            )
        }
        OutlinedTextField(
            value = title,
            onValueChange = { next ->
                title = QuickPhrasesRepository.clampTitle(next)
            },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ChatTestTags.CHAT_QUICK_PHRASE_TITLE_INPUT),
        )
        OutlinedTextField(
            value = content,
            onValueChange = { next ->
                content = ChatDraftsRepository.truncateUtf8Bytes(
                    text = next,
                    maxBytes = QuickPhrasesRepository.MAX_PHRASE_CONTENT_BYTES,
                )
            },
            label = {
                Text(
                    if (kind == QuickPhraseKind.INSTRUCTION) {
                        "Single-turn instruction"
                    } else {
                        "Snippet text"
                    },
                )
            },
            minLines = 3,
            maxLines = 6,
            supportingText = {
                Text(
                    text = "$byteCount / ${QuickPhrasesRepository.MAX_PHRASE_CONTENT_BYTES} B",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ChatTestTags.CHAT_QUICK_PHRASE_CONTENT_INPUT),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (kind == QuickPhraseKind.INSTRUCTION) {
                "Prepended only to your next sent message. Does not alter system prompts."
            } else {
                "Appended directly to your composer draft."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val saved = (existing ?: QuickPhrase(
                        id = UUID.randomUUID().toString(),
                        title = title,
                        content = content,
                        kind = kind,
                    )).copy(
                        title = title.trim(),
                        content = content.trim(),
                        kind = kind,
                    )
                    onSave(saved)
                },
                enabled = canSave,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_QUICK_PHRASE_SAVE_BUTTON),
            ) {
                Text("Save")
            }
        }
    }
}
