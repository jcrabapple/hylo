package app.pixelmark.hylo.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pixelmark.hylo.backup.BackupInventoryCounts
import app.pixelmark.hylo.backup.BackupPreview
import app.pixelmark.hylo.backup.BackupRestoreMode
import app.pixelmark.hylo.backup.BackupValidationException
import app.pixelmark.hylo.backup.HyloBackupManager
import app.pixelmark.hylo.backup.ValidatedBackupImport
import app.pixelmark.hylo.core.security.BackupAuthenticationException
import app.pixelmark.hylo.core.security.BackupFormatException
import app.pixelmark.hylo.core.security.EncryptedBackupCrypto
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupRestoreBanner(
    val message: String,
    val isError: Boolean,
)

data class PendingRestoreSheetState(
    val fileDisplayName: String,
    val isDecrypting: Boolean = false,
    val isRestoring: Boolean = false,
    val errorMessage: String? = null,
    val preview: BackupPreview? = null,
    val selectedMode: BackupRestoreMode = BackupRestoreMode.MERGE,
)

data class BackupRestoreUiState(
    val inventoryCounts: BackupInventoryCounts = BackupInventoryCounts(),
    val includeCredentials: Boolean = false,
    val isExporting: Boolean = false,
    val isLoadingFile: Boolean = false,
    val banner: BackupRestoreBanner? = null,
    val restoreSheet: PendingRestoreSheetState? = null,
)

private data class LocalBackupControlState(
    val includeCredentials: Boolean = false,
    val isExporting: Boolean = false,
    val isLoadingFile: Boolean = false,
    val banner: BackupRestoreBanner? = null,
    val restoreSheet: PendingRestoreSheetState? = null,
)

@HiltViewModel
class BackupRestoreViewModel internal constructor(
    private val backupManager: HyloBackupManager,
    private val appContext: Context?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    @Inject
    constructor(
        backupManager: HyloBackupManager,
        @ApplicationContext context: Context,
    ) : this(
        backupManager = backupManager,
        appContext = context,
        ioDispatcher = Dispatchers.IO,
    )

    private val localState = MutableStateFlow(LocalBackupControlState())

    // Kept strictly in memory (never in SavedStateHandle) and cleared when the restore flow ends.
    private var pendingArchiveBytes: ByteArray? = null
    private var validatedImport: ValidatedBackupImport? = null

    val uiState: StateFlow<BackupRestoreUiState> = combine(
        backupManager.observeLocalCounts(),
        localState,
    ) { counts, local ->
        BackupRestoreUiState(
            inventoryCounts = counts,
            includeCredentials = local.includeCredentials,
            isExporting = local.isExporting,
            isLoadingFile = local.isLoadingFile,
            banner = local.banner,
            restoreSheet = local.restoreSheet,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BackupRestoreUiState(),
    )

    fun setIncludeCredentials(include: Boolean) {
        localState.update { it.copy(includeCredentials = include) }
    }

    fun dismissBanner() {
        localState.update { it.copy(banner = null) }
    }

    fun exportToUri(
        uri: Uri,
        passphrase: CharArray,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val context = appContext
        if (context == null) {
            passphrase.fill('\u0000')
            localState.update {
                it.copy(
                    banner = BackupRestoreBanner(
                        message = "Storage access is unavailable in this environment.",
                        isError = true,
                    ),
                )
            }
            onComplete(false)
            return
        }
        val includeCredentials = localState.value.includeCredentials
        localState.update { it.copy(isExporting = true, banner = null) }

        viewModelScope.launch {
            var succeeded = false
            try {
                val (encryptedBytes, summary) = withContext(ioDispatcher) {
                    backupManager.exportEncryptedBackup(
                        includeCredentials = includeCredentials,
                        passphrase = passphrase,
                    )
                }
                withContext(ioDispatcher) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                        output.write(encryptedBytes)
                        output.flush()
                    } ?: throw IOException("Could not open selected backup destination")
                }
                succeeded = true
                localState.update {
                    it.copy(
                        isExporting = false,
                        banner = BackupRestoreBanner(
                            message = summary.formatConfirmationMessage(isExport = true),
                            isError = false,
                        ),
                    )
                }
            } catch (ex: IllegalArgumentException) {
                localState.update {
                    it.copy(
                        isExporting = false,
                        banner = BackupRestoreBanner(
                            message = ex.message ?: "Passphrase must be at least ${EncryptedBackupCrypto.MIN_PASSPHRASE_LENGTH} characters.",
                            isError = true,
                        ),
                    )
                }
            } catch (_: IOException) {
                localState.update {
                    it.copy(
                        isExporting = false,
                        banner = BackupRestoreBanner(
                            message = "Could not write the encrypted backup file. Please choose another location and try again.",
                            isError = true,
                        ),
                    )
                }
            } catch (_: Exception) {
                localState.update {
                    it.copy(
                        isExporting = false,
                        banner = BackupRestoreBanner(
                            message = "Could not create encrypted backup. Please try again.",
                            isError = true,
                        ),
                    )
                }
            } finally {
                passphrase.fill('\u0000')
            }
            onComplete(succeeded)
        }
    }

    fun loadImportUri(uri: Uri) {
        val context = appContext ?: return
        localState.update { it.copy(isLoadingFile = true, banner = null) }
        viewModelScope.launch {
            try {
                val (fileName, bytes) = withContext(ioDispatcher) {
                    val name = resolveDisplayName(context, uri) ?: "Selected backup"
                    val data = readUriBytesBounded(context, uri, MAX_BACKUP_FILE_BYTES)
                    name to data
                }
                loadImportBytes(bytes = bytes, fileDisplayName = fileName)
            } catch (ex: IllegalArgumentException) {
                localState.update {
                    it.copy(
                        isLoadingFile = false,
                        banner = BackupRestoreBanner(
                            message = ex.message ?: "Selected file is too large to be a Hylo backup.",
                            isError = true,
                        ),
                    )
                }
            } catch (_: IOException) {
                localState.update {
                    it.copy(
                        isLoadingFile = false,
                        banner = BackupRestoreBanner(
                            message = "Could not read the selected backup file.",
                            isError = true,
                        ),
                    )
                }
            }
        }
    }

    fun loadImportBytes(
        bytes: ByteArray,
        fileDisplayName: String,
    ) {
        try {
            backupManager.validateArchiveHeader(bytes)
            clearPendingImportMemory()
            pendingArchiveBytes = bytes.copyOf()
            localState.update {
                it.copy(
                    isLoadingFile = false,
                    banner = null,
                    restoreSheet = PendingRestoreSheetState(
                        fileDisplayName = fileDisplayName,
                    ),
                )
            }
        } catch (_: BackupFormatException) {
            clearPendingImportMemory()
            localState.update {
                it.copy(
                    isLoadingFile = false,
                    restoreSheet = null,
                    banner = BackupRestoreBanner(
                        message = "This file is not a valid .hylo-backup archive. Your local data was not changed.",
                        isError = true,
                    ),
                )
            }
        }
    }

    fun decryptPendingImport(passphrase: CharArray) {
        val archiveBytes = pendingArchiveBytes
        if (archiveBytes == null) {
            passphrase.fill('\u0000')
            return
        }
        localState.update { state ->
            state.copy(
                restoreSheet = state.restoreSheet?.copy(
                    isDecrypting = true,
                    errorMessage = null,
                ),
            )
        }
        viewModelScope.launch {
            try {
                val validated = withContext(ioDispatcher) {
                    backupManager.inspectEncryptedBackup(
                        archiveBytes = archiveBytes,
                        passphrase = passphrase,
                    )
                }
                validatedImport = validated
                localState.update { state ->
                    state.copy(
                        restoreSheet = state.restoreSheet?.copy(
                            isDecrypting = false,
                            errorMessage = null,
                            preview = validated.preview,
                        ),
                    )
                }
            } catch (_: BackupAuthenticationException) {
                localState.update { state ->
                    state.copy(
                        restoreSheet = state.restoreSheet?.copy(
                            isDecrypting = false,
                            errorMessage = "Incorrect passphrase or corrupted backup file. Existing local data was not changed.",
                        ),
                    )
                }
            } catch (ex: BackupFormatException) {
                localState.update { state ->
                    state.copy(
                        restoreSheet = state.restoreSheet?.copy(
                            isDecrypting = false,
                            errorMessage = ex.message ?: "Backup archive format is not supported.",
                        ),
                    )
                }
            } catch (ex: BackupValidationException) {
                localState.update { state ->
                    state.copy(
                        restoreSheet = state.restoreSheet?.copy(
                            isDecrypting = false,
                            errorMessage = ex.message ?: "Backup data failed validation. Existing local data was not changed.",
                        ),
                    )
                }
            } catch (_: Exception) {
                localState.update { state ->
                    state.copy(
                        restoreSheet = state.restoreSheet?.copy(
                            isDecrypting = false,
                            errorMessage = "Could not decrypt this backup file. Existing local data was not changed.",
                        ),
                    )
                }
            } finally {
                passphrase.fill('\u0000')
            }
        }
    }

    fun selectRestoreMode(mode: BackupRestoreMode) {
        localState.update { state ->
            state.copy(
                restoreSheet = state.restoreSheet?.copy(selectedMode = mode),
            )
        }
    }

    fun confirmRestore() {
        val validated = validatedImport ?: return
        val mode = localState.value.restoreSheet?.selectedMode ?: BackupRestoreMode.MERGE
        localState.update { state ->
            state.copy(
                restoreSheet = state.restoreSheet?.copy(
                    isRestoring = true,
                    errorMessage = null,
                ),
            )
        }
        viewModelScope.launch {
            try {
                val summary = withContext(ioDispatcher) {
                    backupManager.applyBackup(
                        validated = validated,
                        mode = mode,
                    )
                }
                clearPendingImportMemory()
                localState.update {
                    it.copy(
                        restoreSheet = null,
                        banner = BackupRestoreBanner(
                            message = summary.formatConfirmationMessage(isExport = false),
                            isError = false,
                        ),
                    )
                }
            } catch (_: Exception) {
                localState.update { state ->
                    state.copy(
                        restoreSheet = state.restoreSheet?.copy(
                            isRestoring = false,
                            errorMessage = "Failed to restore backup. Please try again.",
                        ),
                    )
                }
            }
        }
    }

    fun dismissRestoreSheet() {
        clearPendingImportMemory()
        localState.update { it.copy(restoreSheet = null) }
    }

    override fun onCleared() {
        clearPendingImportMemory()
        super.onCleared()
    }

    private fun clearPendingImportMemory() {
        pendingArchiveBytes?.fill(0)
        pendingArchiveBytes = null
        validatedImport = null
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun readUriBytesBounded(
        context: Context,
        uri: Uri,
        maxBytes: Int,
    ): ByteArray {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected file")
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(
                        "Selected file exceeds the ${maxBytes / (1024 * 1024)} MB backup limit.",
                    )
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    companion object {
        const val MAX_BACKUP_FILE_BYTES: Int = 16 * 1024 * 1024
    }
}
