@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.settings

import android.net.Uri
import androidx.activity.BackEventCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pixelmark.hylo.backup.BackupInventoryCounts
import app.pixelmark.hylo.backup.BackupPreview
import app.pixelmark.hylo.backup.BackupRestoreMode
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBanner
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBannerTone
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.security.EncryptedBackupCrypto
import app.pixelmark.hylo.ui.host.HostControlTestTags
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun BackupRestoreSubScreen(
    viewModel: BackupRestoreViewModel?,
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
    modifier: Modifier = Modifier,
) {
    if (viewModel == null) {
        BackupRestoreSubScreenContent(
            uiState = BackupRestoreUiState(),
            onBack = onBack,
            onToggleIncludeCredentials = {},
            onDismissBanner = {},
            onExportToUri = { _, _, _ -> },
            onLoadImportUri = {},
            onDecryptPendingImport = {},
            onSelectRestoreMode = {},
            onConfirmRestore = {},
            onDismissRestoreSheet = {},
            calmerMotion = calmerMotion,
            categoryBackEdge = categoryBackEdge,
            categoryBackProgress = categoryBackProgress,
            modifier = modifier,
        )
        return
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackupRestoreSubScreenContent(
        uiState = uiState,
        onBack = onBack,
        onToggleIncludeCredentials = viewModel::setIncludeCredentials,
        onDismissBanner = viewModel::dismissBanner,
        onExportToUri = viewModel::exportToUri,
        onLoadImportUri = viewModel::loadImportUri,
        onDecryptPendingImport = viewModel::decryptPendingImport,
        onSelectRestoreMode = viewModel::selectRestoreMode,
        onConfirmRestore = viewModel::confirmRestore,
        onDismissRestoreSheet = viewModel::dismissRestoreSheet,
        calmerMotion = calmerMotion,
        categoryBackEdge = categoryBackEdge,
        categoryBackProgress = categoryBackProgress,
        modifier = modifier,
    )
}

@Composable
internal fun BackupRestoreSubScreenContent(
    uiState: BackupRestoreUiState,
    onBack: () -> Unit,
    onToggleIncludeCredentials: (Boolean) -> Unit,
    onDismissBanner: () -> Unit,
    onExportToUri: (Uri, CharArray, (Boolean) -> Unit) -> Unit,
    onLoadImportUri: (Uri) -> Unit,
    onDecryptPendingImport: (CharArray) -> Unit,
    onSelectRestoreMode: (BackupRestoreMode) -> Unit,
    onConfirmRestore: () -> Unit,
    onDismissRestoreSheet: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    var exportPassphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showExportPassphrase by remember { mutableStateOf(false) }

    val minLength = EncryptedBackupCrypto.MIN_PASSPHRASE_LENGTH
    val isLengthValid = exportPassphrase.length >= minLength
    val isMatching = exportPassphrase.isNotEmpty() && exportPassphrase == confirmPassphrase
    val canExport = isLengthValid && isMatching && !uiState.isExporting && !uiState.isLoadingFile

    val validationError = when {
        exportPassphrase.isNotEmpty() && !isLengthValid ->
            "Passphrase must be at least $minLength characters."
        confirmPassphrase.isNotEmpty() && !isMatching ->
            "Passphrases do not match."
        else -> null
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            val passphraseChars = exportPassphrase.toCharArray()
            onExportToUri(uri, passphraseChars) { succeeded ->
                if (succeeded) {
                    exportPassphrase = ""
                    confirmPassphrase = ""
                    showExportPassphrase = false
                }
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onLoadImportUri(uri)
        }
    }

    val detailScale = if (calmerMotion) 1f else 1f - 0.06f * categoryBackProgress
    val detailCornerDp = if (calmerMotion) 0.dp else (24f * categoryBackProgress).dp

    Box(modifier = modifier.fillMaxSize()) {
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
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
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
                            contentDescription = "Back to settings",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HyloCategoryIconBadge(
                        categoryKey = "security",
                        icon = Icons.Rounded.Security,
                        size = 34.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = "Backup & Restore",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Encrypted local archive",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.BACKUP_RESTORE_SCREEN),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 24.dp + LocalHyloFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val banner = uiState.banner
                if (banner != null) {
                    item(key = "backup_status_banner") {
                        HyloStatusBanner(
                            message = banner.message,
                            tone = if (banner.isError) HyloStatusBannerTone.ERROR else HyloStatusBannerTone.INFO,
                            onDismiss = onDismissBanner,
                            dismissContentDescription = "Dismiss backup status",
                            modifier = Modifier.testTag(HostControlTestTags.BACKUP_STATUS_BANNER),
                        )
                    }
                }

                item(key = "included_data_section") {
                    IncludedDataSection(counts = uiState.inventoryCounts)
                }

                item(key = "create_backup_section") {
                    CreateEncryptedBackupSection(
                        includeCredentials = uiState.includeCredentials,
                        onToggleIncludeCredentials = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onToggleIncludeCredentials(next)
                        },
                        passphrase = exportPassphrase,
                        onPassphraseChange = { exportPassphrase = it },
                        confirmPassphrase = confirmPassphrase,
                        onConfirmPassphraseChange = { confirmPassphrase = it },
                        showPassphrase = showExportPassphrase,
                        onToggleShowPassphrase = { showExportPassphrase = !showExportPassphrase },
                        validationError = validationError,
                        isExporting = uiState.isExporting,
                        canExport = canExport,
                        onExportClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            val timestamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                            createBackupLauncher.launch("hylo-backup-$timestamp.hylo-backup")
                        },
                    )
                }

                item(key = "restore_from_file_section") {
                    RestoreFromFileSection(
                        isLoading = uiState.isLoadingFile,
                        enabled = !uiState.isExporting && !uiState.isLoadingFile,
                        onImportClick = {
                            haptics(HyloHapticEvent.TICK)
                            openBackupLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                        },
                    )
                }
            }
        }
    }

    val restoreSheet = uiState.restoreSheet
    if (restoreSheet != null) {
        RestoreBackupSheet(
            sheetState = restoreSheet,
            onDecrypt = onDecryptPendingImport,
            onSelectMode = onSelectRestoreMode,
            onConfirmRestore = onConfirmRestore,
            onDismiss = onDismissRestoreSheet,
        )
    }
}

@Composable
private fun IncludedDataSection(
    counts: BackupInventoryCounts,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "INCLUDED DATA",
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = HyloShapeTokens.Large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(HostControlTestTags.BACKUP_INCLUDED_DATA_CARD),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BackupSummaryRow(label = "Saved hosts", value = counts.hostCount.toString())
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackupSummaryRow(label = "Preferences", value = "All settings")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackupSummaryRow(label = "Quick phrases", value = counts.quickPhraseCount.toString())
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackupSummaryRow(label = "Starred messages", value = counts.starredMessageCount.toString())
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackupSummaryRow(label = "Routine templates", value = counts.routineTemplateCount.toString())
            }
        }
    }
}

@Composable
private fun BackupSummaryRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CreateEncryptedBackupSection(
    includeCredentials: Boolean,
    onToggleIncludeCredentials: (Boolean) -> Unit,
    passphrase: String,
    onPassphraseChange: (String) -> Unit,
    confirmPassphrase: String,
    onConfirmPassphraseChange: (String) -> Unit,
    showPassphrase: Boolean,
    onToggleShowPassphrase: () -> Unit,
    validationError: String?,
    isExporting: Boolean,
    canExport: Boolean,
    onExportClick: () -> Unit,
) {
    val visualTransformation = if (showPassphrase) {
        VisualTransformation.None
    } else {
        PasswordVisualTransformation()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "CREATE ENCRYPTED BACKUP",
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = HyloShapeTokens.Large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = includeCredentials,
                            role = Role.Switch,
                            onValueChange = onToggleIncludeCredentials,
                        )
                        .testTag(HostControlTestTags.BACKUP_INCLUDE_CREDENTIALS_SWITCH),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Include host credentials",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Encrypts saved tokens inside the .hylo-backup file",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = includeCredentials,
                        onCheckedChange = null,
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Backup passphrase",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = onPassphraseChange,
                            placeholder = { Text("At least ${EncryptedBackupCrypto.MIN_PASSPHRASE_LENGTH} characters") },
                            singleLine = true,
                            visualTransformation = visualTransformation,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                            trailingIcon = {
                                IconButton(
                                    onClick = onToggleShowPassphrase,
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = if (showPassphrase) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = if (showPassphrase) {
                                            "Hide passphrase"
                                        } else {
                                            "Show passphrase"
                                        },
                                    )
                                }
                            },
                            shape = HyloShapeTokens.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(HostControlTestTags.BACKUP_PASSPHRASE_INPUT),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Confirm passphrase",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                        OutlinedTextField(
                            value = confirmPassphrase,
                            onValueChange = onConfirmPassphraseChange,
                            placeholder = { Text("Re-enter passphrase") },
                            singleLine = true,
                            visualTransformation = visualTransformation,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                            isError = validationError != null,
                            shape = HyloShapeTokens.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(HostControlTestTags.BACKUP_CONFIRM_PASSPHRASE_INPUT),
                        )
                    }

                    if (validationError != null) {
                        Text(
                            text = validationError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .padding(start = 2.dp)
                                .testTag(HostControlTestTags.BACKUP_VALIDATION_ERROR),
                        )
                    }

                    Text(
                        text = "AES-256-GCM encrypted. Passphrase cannot be recovered.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }

                Button(
                    onClick = onExportClick,
                    enabled = canExport,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(HostControlTestTags.BACKUP_EXPORT_BUTTON),
                ) {
                    if (isExporting) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            contentDescription = "Encrypting backup",
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Encrypting backup…")
                    } else {
                        Text(
                            text = "Export encrypted backup",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RestoreFromFileSection(
    isLoading: Boolean,
    enabled: Boolean,
    onImportClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "RESTORE FROM FILE",
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = HyloShapeTokens.Large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Choose a .hylo-backup file to preview and merge or replace data",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onImportClick,
                    enabled = enabled,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(HostControlTestTags.BACKUP_IMPORT_BUTTON),
                ) {
                    if (isLoading) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentDescription = "Reading backup file",
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reading backup…")
                    } else {
                        Text(
                            text = "Import .hylo-backup",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RestoreBackupSheet(
    sheetState: PendingRestoreSheetState,
    onDecrypt: (CharArray) -> Unit,
    onSelectMode: (BackupRestoreMode) -> Unit,
    onConfirmRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val modalSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var importPassphrase by remember(sheetState.fileDisplayName) { mutableStateOf("") }
    var showImportPassphrase by remember(sheetState.fileDisplayName) { mutableStateOf(false) }

    HyloBottomSheet(
        onDismissRequest = {
            if (!sheetState.isDecrypting && !sheetState.isRestoring) {
                importPassphrase = ""
                onDismiss()
            }
        },
        sheetState = modalSheetState,
        modifier = Modifier.testTag(HostControlTestTags.BACKUP_RESTORE_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val preview = sheetState.preview
            if (preview == null) {
                Text(
                    text = "Decrypt backup",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = sheetState.fileDisplayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (!sheetState.errorMessage.isNullOrBlank()) {
                    HyloStatusBanner(
                        message = sheetState.errorMessage,
                        tone = HyloStatusBannerTone.ERROR,
                        onDismiss = {},
                        dismissContentDescription = "Error",
                        modifier = Modifier.testTag(HostControlTestTags.BACKUP_RESTORE_ERROR),
                    )
                }

                OutlinedTextField(
                    value = importPassphrase,
                    onValueChange = { importPassphrase = it },
                    label = { Text("Backup passphrase") },
                    singleLine = true,
                    visualTransformation = if (showImportPassphrase) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { showImportPassphrase = !showImportPassphrase },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = if (showImportPassphrase) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showImportPassphrase) {
                                    "Hide passphrase"
                                } else {
                                    "Show passphrase"
                                },
                            )
                        }
                    },
                    shape = HyloShapeTokens.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(HostControlTestTags.BACKUP_RESTORE_PASSPHRASE_INPUT),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            importPassphrase = ""
                            onDismiss()
                        },
                        enabled = !sheetState.isDecrypting,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            val chars = importPassphrase.toCharArray()
                            importPassphrase = ""
                            onDecrypt(chars)
                        },
                        enabled = importPassphrase.isNotEmpty() && !sheetState.isDecrypting,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(HostControlTestTags.BACKUP_RESTORE_DECRYPT_BUTTON),
                    ) {
                        if (sheetState.isDecrypting) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                contentDescription = "Decrypting backup",
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Decrypting…")
                        } else {
                            Text("Decrypt & preview")
                        }
                    }
                }
            } else {
                RestorePreviewContent(
                    preview = preview,
                    selectedMode = sheetState.selectedMode,
                    isRestoring = sheetState.isRestoring,
                    errorMessage = sheetState.errorMessage,
                    onSelectMode = onSelectMode,
                    onConfirmRestore = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onConfirmRestore()
                    },
                    onDismiss = onDismiss,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun RestorePreviewContent(
    preview: BackupPreview,
    selectedMode: BackupRestoreMode,
    isRestoring: Boolean,
    errorMessage: String?,
    onSelectMode: (BackupRestoreMode) -> Unit,
    onConfirmRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    Text(
        text = "Restore preview",
        style = MaterialTheme.typography.titleLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
    )
    val metaLine = buildString {
        if (preview.createdAtEpochMs > 0L) {
            val formatted = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault())
                .format(Date(preview.createdAtEpochMs))
            append(formatted)
        }
        if (preview.appVersionName.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append("Hylo ${preview.appVersionName}")
        }
    }
    if (metaLine.isNotEmpty()) {
        Text(
            text = metaLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (!errorMessage.isNullOrBlank()) {
        HyloStatusBanner(
            message = errorMessage,
            tone = HyloStatusBannerTone.ERROR,
            onDismiss = {},
            modifier = Modifier.testTag(HostControlTestTags.BACKUP_RESTORE_ERROR),
        )
    }

    Surface(
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(HostControlTestTags.BACKUP_RESTORE_PREVIEW_CARD),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BackupSummaryRow(label = "Saved hosts", value = preview.hostCount.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            BackupSummaryRow(label = "Preferences", value = if (preview.preferencesIncluded) "Included" else "None")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            BackupSummaryRow(label = "Quick phrases", value = preview.quickPhraseCount.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            BackupSummaryRow(label = "Starred messages", value = preview.starredMessageCount.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            BackupSummaryRow(label = "Routine templates", value = preview.routineTemplateCount.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            BackupSummaryRow(
                label = "Host credentials",
                value = if (preview.credentialsIncluded) preview.credentialCount.toString() else "Not included",
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RestoreModeOptionCard(
            title = "Merge",
            subtitle = "Keep existing local items and update matching IDs",
            selected = selectedMode == BackupRestoreMode.MERGE,
            onClick = { onSelectMode(BackupRestoreMode.MERGE) },
            modifier = Modifier.testTag(HostControlTestTags.BACKUP_RESTORE_MODE_MERGE),
        )
        RestoreModeOptionCard(
            title = "Replace",
            subtitle = "Overwrite saved hosts, preferences, and libraries",
            selected = selectedMode == BackupRestoreMode.REPLACE,
            onClick = { onSelectMode(BackupRestoreMode.REPLACE) },
            modifier = Modifier.testTag(HostControlTestTags.BACKUP_RESTORE_MODE_REPLACE),
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(
            onClick = onDismiss,
            enabled = !isRestoring,
            shape = HyloShapeTokens.Full,
            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
        ) {
            Text("Cancel")
        }
        Button(
            onClick = onConfirmRestore,
            enabled = !isRestoring,
            shape = HyloShapeTokens.Full,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .testTag(HostControlTestTags.BACKUP_RESTORE_CONFIRM_BUTTON),
        ) {
            if (isRestoring) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    contentDescription = "Restoring backup",
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Restoring…")
            } else {
                Text("Restore backup")
            }
        }
    }
}

@Composable
private fun RestoreModeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Medium,
        color = if (selected) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colorScheme.primary else colorScheme.outlineVariant,
        ),
        modifier = modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
