package app.pixelmark.hylo.backup

import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.PortableUserPreferences
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.MachineCredentials
import kotlinx.serialization.Serializable

class BackupValidationException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

enum class BackupRestoreMode {
    MERGE,
    REPLACE,
}

@Serializable
data class BackupMachineRecord(
    val machineId: String,
    val displayName: String,
    val baseUrl: String,
    val authKind: AuthKind,
    val authProviderName: String,
    val allowPrivateCleartext: Boolean,
    val activeProfileName: String = MachineEntity.DEFAULT_PROFILE_NAME,
    val isPrimary: Boolean = false,
    val lastConnectedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
) {
    fun toEntity(): MachineEntity = MachineEntity(
        machineId = machineId.trim(),
        displayName = displayName.trim().ifBlank { baseUrl.trim() },
        baseUrl = baseUrl.trim(),
        authKind = authKind,
        authProviderName = authProviderName.trim(),
        allowPrivateCleartext = allowPrivateCleartext,
        activeProfileName = activeProfileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
        isPrimary = isPrimary,
        lastConnectedAtEpochMs = lastConnectedAtEpochMs,
        createdAtEpochMs = createdAtEpochMs,
    )

    companion object {
        fun fromEntity(entity: MachineEntity): BackupMachineRecord = BackupMachineRecord(
            machineId = entity.machineId,
            displayName = entity.displayName,
            baseUrl = entity.baseUrl,
            authKind = entity.authKind,
            authProviderName = entity.authProviderName,
            allowPrivateCleartext = entity.allowPrivateCleartext,
            activeProfileName = entity.activeProfileName,
            isPrimary = entity.isPrimary,
            lastConnectedAtEpochMs = entity.lastConnectedAtEpochMs,
            createdAtEpochMs = entity.createdAtEpochMs,
        )
    }
}

@Serializable
data class HyloBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtEpochMs: Long = 0L,
    val appVersionName: String = "",
    val credentialsIncluded: Boolean = false,
    val machines: List<BackupMachineRecord> = emptyList(),
    val preferences: PortableUserPreferences = PortableUserPreferences(),
    val quickPhrases: List<QuickPhrase> = emptyList(),
    val starredMessages: List<StarredMessageRecord> = emptyList(),
    val routineTemplates: List<SavedRoutineTemplate> = emptyList(),
    val credentials: Map<String, MachineCredentials> = emptyMap(),
) {
    override fun toString(): String =
        "HyloBackupPayload(schemaVersion=$schemaVersion, createdAtEpochMs=$createdAtEpochMs, " +
            "appVersionName=$appVersionName, credentialsIncluded=$credentialsIncluded, " +
            "machines=${machines.size}, quickPhrases=${quickPhrases.size}, " +
            "starredMessages=${starredMessages.size}, routineTemplates=${routineTemplates.size}, " +
            "credentials=${credentials.size}[REDACTED])"

    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}

data class BackupInventoryCounts(
    val hostCount: Int = 0,
    val quickPhraseCount: Int = 0,
    val starredMessageCount: Int = 0,
    val routineTemplateCount: Int = 0,
)

data class BackupPreview(
    val schemaVersion: Int,
    val createdAtEpochMs: Long,
    val appVersionName: String,
    val hostCount: Int,
    val preferencesIncluded: Boolean,
    val quickPhraseCount: Int,
    val starredMessageCount: Int,
    val routineTemplateCount: Int,
    val credentialCount: Int,
    val credentialsIncluded: Boolean,
)

data class ValidatedBackupImport(
    val preview: BackupPreview,
    internal val payload: HyloBackupPayload,
)

data class BackupOperationSummary(
    val hostCount: Int,
    val preferencesIncluded: Boolean,
    val quickPhraseCount: Int,
    val starredMessageCount: Int,
    val routineTemplateCount: Int,
    val credentialCount: Int,
    val mode: BackupRestoreMode? = null,
) {
    fun formatConfirmationMessage(isExport: Boolean): String {
        val parts = buildList {
            add("$hostCount ${plural(hostCount, "host")}")
            if (preferencesIncluded) add("preferences")
            add("$quickPhraseCount ${plural(quickPhraseCount, "quick phrase")}")
            add("$starredMessageCount ${plural(starredMessageCount, "starred message")}")
            add("$routineTemplateCount ${plural(routineTemplateCount, "routine template")}")
            if (credentialCount > 0) {
                add("$credentialCount ${plural(credentialCount, "credential")}")
            }
        }
        val prefix = if (isExport) {
            "Encrypted backup saved"
        } else {
            val modeLabel = when (mode) {
                BackupRestoreMode.REPLACE -> "Replace"
                BackupRestoreMode.MERGE, null -> "Merge"
            }
            "Backup restored ($modeLabel)"
        }
        return "$prefix: ${parts.joinToString(", ")}."
    }

    private fun plural(count: Int, singular: String): String =
        if (count == 1) singular else "${singular}s"
}
