@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily

/**
 * Subtle inline pills showing a session's assigned local folder, tags, and cached Gateway project.
 */
@Composable
internal fun SessionOrganizationBadges(
    folderName: String?,
    tagNames: List<String>,
    projectName: String?,
    modifier: Modifier = Modifier,
) {
    if (folderName.isNullOrBlank() && tagNames.isEmpty() && projectName.isNullOrBlank()) return
    val colorScheme = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!projectName.isNullOrBlank()) {
            Surface(
                shape = HyloShapeTokens.ExtraSmall,
                color = colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                contentColor = colorScheme.onTertiaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Workspaces,
                        contentDescription = null,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (!folderName.isNullOrBlank()) {
            Surface(
                shape = HyloShapeTokens.ExtraSmall,
                color = colorScheme.primaryContainer.copy(alpha = 0.72f),
                contentColor = colorScheme.onPrimaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        tagNames.take(3).forEach { tagName ->
            Surface(
                shape = HyloShapeTokens.ExtraSmall,
                color = colorScheme.secondaryContainer.copy(alpha = 0.72f),
                contentColor = colorScheme.onSecondaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Label,
                        contentDescription = null,
                        modifier = Modifier.size(10.dp),
                    )
                    Text(
                        text = tagName,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (tagNames.size > 3) {
            Text(
                text = stringResource(R.string.chat_org_more_tags, tagNames.size - 3),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Bottom sheet for creating, renaming, reordering, one-level nesting, and deleting local folders
 * and tags scoped to the active machine.
 */
@Composable
internal fun ChatFoldersAndTagsManagerSheet(
    folders: List<ChatFolderEntity>,
    tags: List<ChatTagEntity>,
    onDismiss: () -> Unit,
    onCreateFolder: (name: String, parentFolderId: String?) -> Unit,
    onRenameFolder: (folderId: String, newName: String) -> Unit,
    onMoveFolderOrder: (folderId: String, direction: Int) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onCreateTag: (name: String) -> Unit,
    onRenameTag: (tagId: String, newName: String) -> Unit,
    onDeleteTag: (tagId: String) -> Unit,
) {
    var newFolderName by remember { mutableStateOf("") }
    var selectedParentId by remember { mutableStateOf<String?>(null) }
    var newTagName by remember { mutableStateOf("") }
    var renamingFolder by remember { mutableStateOf<ChatFolderEntity?>(null) }
    var renamingTag by remember { mutableStateOf<ChatTagEntity?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    val topLevelFolders = remember(folders) { folders.filter { it.parentFolderId == null } }
    val childrenByParent = remember(folders) {
        folders.filter { it.parentFolderId != null }.groupBy { it.parentFolderId }
    }

    HyloBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(ChatTestTags.CHATS_ORG_MANAGER_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_org_folders_tags_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            // ── Folders section ─────────────────────────────────────────────────────────────
            Text(
                text = stringResource(R.string.chat_org_folders_heading),
                style = MaterialTheme.typography.labelSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text(stringResource(R.string.chat_org_new_folder_placeholder)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(ChatTestTags.CHATS_FOLDER_CREATE_INPUT),
                )
                FilledTonalButton(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateFolder(trimmed, selectedParentId)
                            newFolderName = ""
                            selectedParentId = null
                        }
                    },
                    enabled = newFolderName.isNotBlank(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHATS_FOLDER_CREATE_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.chat_org_create_folder_cd),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (topLevelFolders.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = selectedParentId == null,
                        onClick = { selectedParentId = null },
                        label = { Text(stringResource(R.string.chat_org_top_level), style = MaterialTheme.typography.labelSmall) },
                        shape = HyloShapeTokens.Full,
                    )
                    topLevelFolders.forEach { root ->
                        FilterChip(
                            selected = selectedParentId == root.folderId,
                            onClick = {
                                selectedParentId = if (selectedParentId == root.folderId) null else root.folderId
                            },
                            label = { Text(stringResource(R.string.chat_org_inside_folder, root.name), style = MaterialTheme.typography.labelSmall) },
                            shape = HyloShapeTokens.Full,
                        )
                    }
                }
            }

            if (folders.isEmpty()) {
                Text(
                    text = stringResource(R.string.chat_org_no_folders),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    topLevelFolders.forEachIndexed { idx, root ->
                        FolderManagerRow(
                            folder = root,
                            isNested = false,
                            canMoveUp = idx > 0,
                            canMoveDown = idx < topLevelFolders.lastIndex,
                            onMoveUp = { onMoveFolderOrder(root.folderId, -1) },
                            onMoveDown = { onMoveFolderOrder(root.folderId, +1) },
                            onRename = {
                                renamingFolder = root
                                renameDraft = root.name
                            },
                            onDelete = { onDeleteFolder(root.folderId) },
                        )
                        val children = childrenByParent[root.folderId].orEmpty()
                        children.forEachIndexed { cIdx, child ->
                            FolderManagerRow(
                                folder = child,
                                isNested = true,
                                canMoveUp = cIdx > 0,
                                canMoveDown = cIdx < children.lastIndex,
                                onMoveUp = { onMoveFolderOrder(child.folderId, -1) },
                                onMoveDown = { onMoveFolderOrder(child.folderId, +1) },
                                onRename = {
                                    renamingFolder = child
                                    renameDraft = child.name
                                },
                                onDelete = { onDeleteFolder(child.folderId) },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // ── Tags section ────────────────────────────────────────────────────────────────
            Text(
                text = stringResource(R.string.chat_org_tags_heading),
                style = MaterialTheme.typography.labelSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    placeholder = { Text(stringResource(R.string.chat_org_new_tag_placeholder)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(ChatTestTags.CHATS_TAG_CREATE_INPUT),
                )
                FilledTonalButton(
                    onClick = {
                        val trimmed = newTagName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateTag(trimmed)
                            newTagName = ""
                        }
                    },
                    enabled = newTagName.isNotBlank(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHATS_TAG_CREATE_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.chat_org_create_tag_cd),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (tags.isEmpty()) {
                Text(
                    text = stringResource(R.string.chat_org_no_tags),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { tag ->
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Label,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = tag.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        renamingTag = tag
                                        renameDraft = tag.name
                                    },
                                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = stringResource(R.string.chat_org_rename_tag_cd, tag.name),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteTag(tag.tagId) },
                                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.chat_org_delete_tag_cd, tag.name),
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    renamingFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { renamingFolder = null },
            title = { Text(stringResource(R.string.chat_org_rename_folder_title)) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.chat_org_folder_name_label)) },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameFolder(folder.folderId, renameDraft)
                        renamingFolder = null
                    },
                    enabled = renameDraft.isNotBlank(),
                ) {
                    Text(stringResource(R.string.chat_org_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingFolder = null }) { Text(stringResource(R.string.chat_org_cancel)) }
            },
        )
    }

    renamingTag?.let { tag ->
        AlertDialog(
            onDismissRequest = { renamingTag = null },
            title = { Text(stringResource(R.string.chat_org_rename_tag_title)) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.chat_org_tag_name_label)) },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameTag(tag.tagId, renameDraft)
                        renamingTag = null
                    },
                    enabled = renameDraft.isNotBlank(),
                ) {
                    Text(stringResource(R.string.chat_org_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTag = null }) { Text(stringResource(R.string.chat_org_cancel)) }
            },
        )
    }
}

@Composable
private fun FolderManagerRow(
    folder: ChatFolderEntity,
    isNested: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isNested) 20.dp else 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isNested) Icons.Rounded.SubdirectoryArrowRight else Icons.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = stringResource(R.string.chat_org_move_folder_up_cd, folder.name),
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = stringResource(R.string.chat_org_move_folder_down_cd, folder.name),
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onRename,
                modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.chat_org_rename_folder_cd, folder.name),
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.chat_org_delete_folder_cd, folder.name),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Bottom sheet to assign a folder and toggle tags for either a single session or a multi-selected batch.
 */
@Composable
internal fun SessionOrganizationSheet(
    title: String,
    folders: List<ChatFolderEntity>,
    tags: List<ChatTagEntity>,
    currentFolderId: String?,
    currentTagIds: Set<String>,
    onDismiss: () -> Unit,
    onSelectFolder: (folderId: String?) -> Unit,
    onToggleTag: (tagId: String, currentlyAttached: Boolean) -> Unit,
    onCreateFolder: (name: String) -> Unit,
    onCreateTag: (name: String) -> Unit,
) {
    var quickFolderName by remember { mutableStateOf("") }
    var quickTagName by remember { mutableStateOf("") }

    val orderedFolders = remember(folders) {
        val roots = folders.filter { it.parentFolderId == null }
        val byParent = folders.filter { it.parentFolderId != null }.groupBy { it.parentFolderId }
        buildList {
            for (root in roots) {
                add(root to false)
                byParent[root.folderId].orEmpty().forEach { child -> add(child to true) }
            }
        }
    }

    HyloBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(ChatTestTags.CHATS_SESSION_ORG_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = stringResource(R.string.chat_org_folder_heading),
                style = MaterialTheme.typography.labelSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = currentFolderId == null,
                    onClick = { onSelectFolder(null) },
                    label = { Text(stringResource(R.string.chat_org_unfiled)) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (currentFolderId == null) Icons.Rounded.Check else Icons.Rounded.FolderOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                )
                orderedFolders.forEach { (folder, isNested) ->
                    val selected = currentFolderId == folder.folderId
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectFolder(folder.folderId) },
                        label = {
                            Text(
                                if (isNested) {
                                    stringResource(R.string.chat_org_nested_folder, folder.name)
                                } else {
                                    folder.name
                                },
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = quickFolderName,
                    onValueChange = { quickFolderName = it },
                    placeholder = { Text(stringResource(R.string.chat_org_quick_folder_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = {
                        val trimmed = quickFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateFolder(trimmed)
                            quickFolderName = ""
                        }
                    },
                    enabled = quickFolderName.isNotBlank(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.chat_org_add))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text(
                text = stringResource(R.string.chat_org_tags_heading),
                style = MaterialTheme.typography.labelSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (tags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tags.forEach { tag ->
                        val attached = tag.tagId in currentTagIds
                        FilterChip(
                            selected = attached,
                            onClick = { onToggleTag(tag.tagId, attached) },
                            label = { Text(tag.name) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (attached) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Label,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.chat_org_no_tags_add_below),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = quickTagName,
                    onValueChange = { quickTagName = it },
                    placeholder = { Text(stringResource(R.string.chat_org_quick_tag_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = {
                        val trimmed = quickTagName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateTag(trimmed)
                            quickTagName = ""
                        }
                    },
                    enabled = quickTagName.isNotBlank(),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.chat_org_add))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
