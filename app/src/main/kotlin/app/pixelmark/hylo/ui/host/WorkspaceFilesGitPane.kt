@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.host

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloRichSegmentedCard
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloMarquee
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.FsReadTextResponse

private const val MAX_INLINE_EDIT_BYTES: Long = 256L * 1024L

/**
 * Line-chunked `LazyColumn` preview used for oversized inline files, diffs and subagent tails so
 * large payloads are never laid out as a single giant `Text` (HOST-01).
 */
@Composable
internal fun LineChunkedTextPreview(
    text: String,
    modifier: Modifier = Modifier,
    chunkLineCount: Int = 80,
    horizontalScroll: Boolean = true,
) {
    val chunks = remember(text, chunkLineCount) {
        if (text.isEmpty()) {
            emptyList()
        } else {
            text.split('\n').chunked(chunkLineCount).map { lines -> lines.joinToString("\n") }
        }
    }
    val sharedScrollState = rememberScrollState()
    LazyColumn(modifier = modifier) {
        itemsIndexed(items = chunks, key = { idx, _ -> idx }) { _, chunk ->
            Text(
                text = chunk,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                softWrap = !horizontalScroll,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (horizontalScroll) {
                            Modifier.horizontalScroll(sharedScrollState)
                        } else {
                            Modifier
                        },
                    )
                    .padding(12.dp),
            )
        }
    }
}

@Composable
internal fun WorkspaceFilesGitPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onLaunchExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WorkspaceSubMode.entries.forEach { mode ->
                val icon = when (mode) {
                    WorkspaceSubMode.FILES -> Icons.Rounded.Folder
                    WorkspaceSubMode.GIT -> Icons.Rounded.Difference
                }
                HostSubModePill(
                    label = mode.label,
                    selected = uiState.workspaceSubMode == mode,
                    icon = icon,
                    onClick = { viewModel.selectWorkspaceSubMode(mode) },
                    modifier = Modifier.testTag("${HostControlTestTags.SUBMODE_PREFIX}${mode.name}"),
                )
            }
        }

        when (uiState.workspaceSubMode) {
            WorkspaceSubMode.FILES -> FilesBrowserSubPane(uiState = uiState, viewModel = viewModel)
            WorkspaceSubMode.GIT -> GitManagerSubPane(
                uiState = uiState,
                viewModel = viewModel,
                onLaunchExternalUrl = onLaunchExternalUrl,
            )
        }
    }
}

@Composable
private fun FilesBrowserSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    val context = LocalContext.current
    var showCreateFileSheet by rememberSaveable { mutableStateOf(false) }
    var showCreateFolderSheet by rememberSaveable { mutableStateOf(false) }
    var pendingDeletePath by rememberSaveable { mutableStateOf<String?>(null) }
    var pathDraft by rememberSaveable(uiState.currentPath) { mutableStateOf(uiState.currentPath) }
    var showHiddenFiles by rememberSaveable { mutableStateOf(false) }

    val hiddenCount = remember(uiState.directoryEntries) {
        uiState.directoryEntries.count { it.name.startsWith(".") }
    }
    val visibleEntries = remember(uiState.directoryEntries, showHiddenFiles) {
        if (showHiddenFiles) {
            uiState.directoryEntries
        } else {
            uiState.directoryEntries.filterNot { it.name.startsWith(".") }
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.uploadDocumentUriToWorkspace(context = context, uri = uri)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "fs_toolbar") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = viewModel::navigateUpDirectory,
                            enabled = uiState.currentPath.isNotBlank() && uiState.currentPath != "/",
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent folder")
                        }
                        if (uiState.defaultCwd.isNotBlank() && uiState.currentPath != uiState.defaultCwd) {
                            IconButton(
                                onClick = viewModel::navigateHomeDirectory,
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(HostControlTestTags.WORKSPACE_HOME_BUTTON),
                            ) {
                                Icon(Icons.Rounded.Home, contentDescription = "Default workspace")
                            }
                        }
                        OutlinedTextField(
                            value = pathDraft,
                            onValueChange = { pathDraft = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            placeholder = { Text("/path/on/host") },
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { viewModel.browseDirectory(pathDraft) }),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = { viewModel.browseDirectory(pathDraft) },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text("Go")
                        }
                    }

                    if (uiState.currentPath.isNotBlank()) {
                        WorkspacePathBreadcrumbs(
                            currentPath = uiState.currentPath,
                            onNavigate = viewModel::browseDirectory,
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val canMutateWorkspace = uiState.currentPath.isNotBlank() && !uiState.isBusy
                        OutlinedButton(
                            onClick = { showCreateFileSheet = true },
                            enabled = canMutateWorkspace,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New File")
                        }
                        OutlinedButton(
                            onClick = { showCreateFolderSheet = true },
                            enabled = canMutateWorkspace,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New Folder")
                        }
                        FilledTonalButton(
                            onClick = { uploadLauncher.launch(arrayOf("*/*")) },
                            enabled = canMutateWorkspace,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Upload")
                        }
                    }
                }
            }
        }

        if (!uiState.directoryError.isNullOrBlank()) {
            item(key = "fs_dir_error") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Directory error: ${uiState.directoryError}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        if (uiState.directoryEntries.isNotEmpty()) {
            item(key = "fs_summary_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val hiddenNote = if (!showHiddenFiles && hiddenCount > 0) {
                        " · ${formatHostInt(hiddenCount)} hidden"
                    } else {
                        ""
                    }
                    Text(
                        text = "${formatHostInt(visibleEntries.size)} ${if (visibleEntries.size == 1) "item" else "items"}$hiddenNote",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (hiddenCount > 0) {
                        FilterChip(
                            selected = showHiddenFiles,
                            onClick = { showHiddenFiles = !showHiddenFiles },
                            shape = HyloShapeTokens.Full,
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = showHiddenFiles,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            ),
                            leadingIcon = {
                                Icon(
                                    imageVector = if (showHiddenFiles) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = if (showHiddenFiles) "Hide dotfiles" else "Show hidden",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            },
                            modifier = Modifier.testTag(HostControlTestTags.WORKSPACE_SHOW_HIDDEN_TOGGLE),
                        )
                    }
                }
            }
        }

        if (visibleEntries.isEmpty() && hiddenCount > 0) {
            item(key = "fs_all_hidden_empty") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "All ${formatHostInt(hiddenCount)} items in this folder are hidden",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        OutlinedButton(
                            onClick = { showHiddenFiles = true },
                            shape = HyloShapeTokens.Full,
                        ) {
                            Text("Show hidden files")
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = visibleEntries,
                key = { _, entry -> entry.path.ifBlank { entry.name } },
            ) { _, entry ->
                var menuExpanded by remember { mutableStateOf(false) }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    onClick = {
                        if (entry.isDirectory) {
                            viewModel.browseDirectory(entry.path)
                        } else {
                            viewModel.openTextFile(entry.path)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${HostControlTestTags.FILE_ROW_PREFIX}${entry.name}"),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                                contentDescription = null,
                                tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        Icons.Rounded.MoreVert,
                                        contentDescription = "Actions for ${entry.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (entry.isDirectory) "Open folder" else "Open file")
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (entry.isDirectory) {
                                                    Icons.Rounded.Folder
                                                } else {
                                                    Icons.AutoMirrored.Rounded.InsertDriveFile
                                                },
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            if (entry.isDirectory) {
                                                viewModel.browseDirectory(entry.path)
                                            } else {
                                                viewModel.openTextFile(entry.path)
                                            }
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text("Delete", color = MaterialTheme.colorScheme.error)
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            pendingDeletePath = entry.path
                                        },
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )
                    }
                }
            }
        }
    }

    val entryToDelete = pendingDeletePath?.let { path ->
        uiState.directoryEntries.firstOrNull { it.path == path }
    }
    if (entryToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeletePath = null },
            title = {
                Text(
                    text = if (entryToDelete.isDirectory) "Delete folder?" else "Delete file?",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = "Permanently delete '${entryToDelete.name}'${if (entryToDelete.isDirectory) " and its contents" else ""} from the host workspace?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeletePath = null
                        viewModel.deleteWorkspacePath(entryToDelete.path, recursive = entryToDelete.isDirectory)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeletePath = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    uiState.openFile?.let { file ->
        FileEditorSheet(
            file = file,
            isBusy = uiState.isBusy,
            onDismiss = viewModel::closeTextFile,
            onSave = { updatedText -> viewModel.saveTextFile(file.path, updatedText) },
        )
    }

    if (showCreateFileSheet) {
        SimpleNameInputSheet(
            title = "Create File",
            label = "File name (e.g. notes.md)",
            actionLabel = "Create",
            onDismiss = { showCreateFileSheet = false },
            onConfirm = { name ->
                viewModel.createNewWorkspaceFile(name)
                showCreateFileSheet = false
            },
        )
    }

    if (showCreateFolderSheet) {
        SimpleNameInputSheet(
            title = "Create Folder",
            label = "Folder name",
            actionLabel = "Create",
            onDismiss = { showCreateFolderSheet = false },
            onConfirm = { name ->
                viewModel.createWorkspaceDirectory(name)
                showCreateFolderSheet = false
            },
        )
    }
}

@Composable
private fun WorkspacePathBreadcrumbs(
    currentPath: String,
    onNavigate: (String) -> Unit,
) {
    val segments = remember(currentPath) {
        val normalized = currentPath.trimEnd('/').ifBlank { "/" }
        if (normalized == "/") {
            listOf("/" to "/")
        } else {
            val parts = normalized.split('/').filter { it.isNotBlank() }
            buildList {
                if (currentPath.startsWith("/")) {
                    add("/" to "/")
                }
                var running = ""
                parts.forEach { part ->
                    running = if (running.isEmpty() && !currentPath.startsWith("/")) {
                        part
                    } else {
                        "$running/$part"
                    }
                    add(part to running)
                }
            }
        }
    }
    val scrollState = rememberScrollState()
    LaunchedEffect(currentPath) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segments.forEachIndexed { idx, (label, targetPath) ->
            val isLast = idx == segments.lastIndex
            if (idx > 0) {
                Text(
                    text = "›",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = HyloShapeTokens.Full,
                color = if (isLast) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                modifier = Modifier
                    .clip(HyloShapeTokens.Full)
                    .clickable(enabled = !isLast, role = Role.Button) {
                        onNavigate(targetPath)
                    }
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
            ) {
                Box(
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = if (isLast) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FileEditorSheet(
    file: FsReadTextResponse,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var content by rememberSaveable(file.path, file.text) { mutableStateOf(file.text) }
    val isOversized = file.byteSize > MAX_INLINE_EDIT_BYTES || file.text.length > MAX_INLINE_EDIT_BYTES
    val isReadOnlyPreview = !file.binary && (file.truncated || isOversized)
    val previewChunks = remember(file.text, isReadOnlyPreview) {
        if (isReadOnlyPreview) {
            file.text.split('\n').chunked(80).map { lines -> lines.joinToString("\n") }
        } else {
            emptyList()
        }
    }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "file_editor_header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = file.path.substringAfterLast('/'),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        text = "${file.path} · ${formatHostByteSize(file.byteSize)}" +
                            if (file.truncated) " (truncated)" else if (isOversized) " (read-only preview)" else "",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (file.binary) {
                item(key = "file_editor_binary") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Binary file (${file.mimeType}). Inline text editing is disabled.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            } else if (isReadOnlyPreview) {
                item(key = "file_editor_readonly_banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (isOversized) {
                                "File is larger than ${formatHostByteSize(MAX_INLINE_EDIT_BYTES)}; inline editing is disabled. Showing a read-only preview."
                            } else {
                                "File was truncated by the host; showing a read-only preview."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
                itemsIndexed(
                    items = previewChunks,
                    key = { idx, _ -> "file_preview_$idx" },
                ) { _, chunk ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = chunk,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            softWrap = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                }
            } else {
                item(key = "file_editor_input") {
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        minLines = 10,
                        maxLines = 22,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(HostControlTestTags.FILE_EDITOR_INPUT),
                    )
                }
            }

            item(key = "file_editor_actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    OutlinedButton(onClick = onDismiss) { Text("Close") }
                    if (!file.binary && !isReadOnlyPreview) {
                        Button(
                            onClick = { onSave(content) },
                            enabled = !isBusy,
                            modifier = Modifier.testTag(HostControlTestTags.FILE_EDITOR_SAVE),
                        ) { Text("Save") }
                    }
                }
            }
        }
    }
}

@Composable
private fun GitManagerSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onLaunchExternalUrl: (String) -> Unit,
) {
    val status = uiState.gitStatus
    var commitMessage by rememberSaveable { mutableStateOf("") }
    var showAddWorktreeSheet by rememberSaveable { mutableStateOf(false) }
    var pendingRevertFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCheckoutBranch by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRemoveWorktreePath by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreatePrConfirm by rememberSaveable { mutableStateOf(false) }

    if (status == null) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Not a Git repository", style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = "Current path '${uiState.currentPath}' is outside a Git repo. Navigate to a repository in Files to manage branches, diffs, commits, PRs, and worktrees.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Branch & Status summary card
        item(key = "git_summary") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = status.branch ?: if (status.detached) "HEAD (detached)" else "unknown",
                            style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFamily = HyloMonoFontFamily),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                                .hyloMarquee(),
                        )
                        Text(
                            text = "↑${status.ahead} ↓${status.behind}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = "${status.staged} staged · ${status.unstaged} modified · ${status.untracked} untracked · +${status.added}/-${status.removed}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { viewModel.stageGit(null) },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.GIT_STAGE_ALL_BUTTON),
                        ) { Text("Stage All") }

                        OutlinedButton(
                            onClick = { viewModel.unstageGit(null) },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) { Text("Unstage All") }

                        OutlinedButton(
                            onClick = viewModel::pushGit,
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.GIT_PUSH_BUTTON),
                        ) { Text("Push") }

                        if (uiState.gitShipInfo?.ghReady == true) {
                            val activePr = uiState.gitShipInfo.pr
                            if (activePr != null && activePr.url.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onLaunchExternalUrl(activePr.url) },
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("PR #${activePr.number ?: ""}")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { showCreatePrConfirm = true },
                                    enabled = !uiState.isBusy,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) { Text("Create PR") }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = commitMessage,
                        onValueChange = { commitMessage = it },
                        label = { Text("Commit message") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(HostControlTestTags.GIT_COMMIT_INPUT),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        Button(
                            onClick = {
                                viewModel.commitGit(commitMessage, push = false) {
                                    commitMessage = ""
                                }
                            },
                            enabled = !uiState.isBusy && status.staged > 0 && commitMessage.isNotBlank(),
                            modifier = Modifier.testTag(HostControlTestTags.GIT_COMMIT_BUTTON),
                        ) { Text("Commit") }
                        FilledTonalButton(
                            onClick = {
                                viewModel.commitGit(commitMessage, push = true) {
                                    commitMessage = ""
                                }
                            },
                            enabled = !uiState.isBusy && status.staged > 0 && commitMessage.isNotBlank(),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) { Text("Commit & Push") }
                    }
                }
            }
        }

        // Changed files list
        if (uiState.gitReviewFiles.isNotEmpty() || status.files.isNotEmpty()) {
            item(key = "git_files_header") {
                Text(
                    text = "Changed Files",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            val displayFiles = if (uiState.gitReviewFiles.isNotEmpty()) {
                uiState.gitReviewFiles
            } else {
                status.files.map {
                    app.pixelmark.hylo.core.protocol.GitReviewFileItem(
                        path = it.path,
                        status = if (it.untracked) "untracked" else "modified",
                        staged = it.staged,
                    )
                }
            }
            itemsIndexed(
                items = displayFiles,
                key = { _, file -> "${file.path}_${file.staged}" },
            ) { idx, file ->
                HyloRichSegmentedCard(
                    index = idx,
                    count = displayFiles.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = file.path,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "+${file.added} -${file.removed}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.openGitDiff(file.path, file.staged) },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Icon(Icons.Rounded.Difference, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Diff")
                            }
                            if (file.staged) {
                                OutlinedButton(
                                    onClick = { viewModel.unstageGit(file.path) },
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) { Text("Unstage") }
                            } else {
                                FilledTonalButton(
                                    onClick = { viewModel.stageGit(file.path) },
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) { Text("Stage") }
                            }
                            OutlinedButton(
                                onClick = { pendingRevertFilePath = file.path },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Revert")
                            }
                        }
                    }
                }
            }
        }

        // Branches
        if (uiState.gitBranches.isNotEmpty()) {
            item(key = "git_branches") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Branches",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uiState.gitBranches.filterNot { it.isRemote }.forEach { branch ->
                            HostOptionPill(
                                label = branch.name,
                                selected = branch.checkedOut,
                                monospace = true,
                                onClick = { if (!branch.checkedOut) pendingCheckoutBranch = branch.name },
                            )
                        }
                    }
                }
            }
        }

        // Worktrees
        item(key = "git_worktrees_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Worktrees (${uiState.gitWorktrees.size})",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedButton(
                    onClick = { showAddWorktreeSheet = true },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Worktree")
                }
            }
        }

        itemsIndexed(
            items = uiState.gitWorktrees,
            key = { _, wt -> wt.path },
        ) { idx, wt ->
            HyloRichSegmentedCard(
                index = idx,
                count = uiState.gitWorktrees.size,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = wt.branch ?: "(detached)",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                        )
                        Text(
                            text = wt.path,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!wt.isMain) {
                        OutlinedButton(
                            onClick = { pendingRemoveWorktreePath = wt.path },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) { Text("Remove") }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = "main",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        if (uiState.gitPrs.isNotEmpty()) {
            item(key = "git_prs_header") {
                Text(
                    text = "Pull Requests (${uiState.gitPrs.size})",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            itemsIndexed(
                items = uiState.gitPrs,
                key = { _, pr -> pr.number },
            ) { idx, pr ->
                SegmentedListItem(
                    onClick = { if (pr.url.isNotBlank()) onLaunchExternalUrl(pr.url) },
                    shapes = ListItemDefaults.segmentedShapes(index = idx, count = uiState.gitPrs.size),
                    colors = HyloSegmentedListDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    supportingContent = {
                        Text(
                            text = "${pr.branch} · ${pr.state}${if (pr.draft) " (draft)" else ""}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier = Modifier.hyloSegmentedListItem(idx, uiState.gitPrs.size),
                ) {
                    Text("#${pr.number} · ${pr.title}", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }

    if (uiState.activeDiffFile != null && uiState.activeDiffText != null) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        HyloBottomSheet(onDismissRequest = viewModel::closeGitDiff, sheetState = sheetState) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Diff · ${uiState.activeDiffFile}",
                    style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFamily = HyloMonoFontFamily),
                )
                HorizontalDivider()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LineChunkedTextPreview(
                        text = uiState.activeDiffText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showAddWorktreeSheet) {
        AddWorktreeSheet(
            isBusy = uiState.isBusy,
            onDismiss = { showAddWorktreeSheet = false },
            onAdd = { name, branch ->
                viewModel.addWorktree(name, branch)
                showAddWorktreeSheet = false
            },
        )
    }

    if (showCreatePrConfirm) {
        AlertDialog(
            onDismissRequest = { showCreatePrConfirm = false },
            title = { Text("Create pull request?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Create a pull request for the current branch using the configured GitHub CLI?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreatePrConfirm = false
                        viewModel.createGitPr()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Create PR") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreatePrConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    val fileToRevert = pendingRevertFilePath
    if (fileToRevert != null) {
        AlertDialog(
            onDismissRequest = { pendingRevertFilePath = null },
            title = { Text("Discard file changes?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Revert uncommitted edits in '${fileToRevert.substringAfterLast('/')}'?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRevertFilePath = null
                        viewModel.revertGitFile(fileToRevert)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Revert") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRevertFilePath = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    val branchToCheckout = pendingCheckoutBranch
    if (branchToCheckout != null) {
        AlertDialog(
            onDismissRequest = { pendingCheckoutBranch = null },
            title = { Text("Switch Git branch?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Check out branch '$branchToCheckout' in this repository?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingCheckoutBranch = null
                        viewModel.switchBranch(branchToCheckout)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Switch") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingCheckoutBranch = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    val worktreeToRemove = pendingRemoveWorktreePath
    if (worktreeToRemove != null) {
        AlertDialog(
            onDismissRequest = { pendingRemoveWorktreePath = null },
            title = { Text("Remove worktree?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Remove linked worktree '${worktreeToRemove.substringAfterLast('/')}'?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRemoveWorktreePath = null
                        viewModel.removeWorktree(worktreeToRemove)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveWorktreePath = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SimpleNameInputSheet(
    title: String,
    label: String,
    actionLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf("") }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = { onConfirm(value) }, enabled = value.isNotBlank()) { Text(actionLabel) }
            }
        }
    }
}

@Composable
private fun AddWorktreeSheet(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onAdd: (name: String, branch: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("") }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Add Git Worktree", style = MaterialTheme.typography.titleLargeEmphasized)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Worktree Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = branch,
                onValueChange = { branch = it },
                label = { Text("Branch Name (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = { onAdd(name, branch) },
                    enabled = !isBusy && (name.isNotBlank() || branch.isNotBlank()),
                ) { Text("Create Worktree") }
            }
        }
    }
}
