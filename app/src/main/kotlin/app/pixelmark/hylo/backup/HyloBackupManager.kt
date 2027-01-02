package app.pixelmark.hylo.backup

import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.database.prefs.QuickPhrasesRepository
import app.pixelmark.hylo.core.database.prefs.RoutineTemplatesRepository
import app.pixelmark.hylo.core.database.prefs.toPortable
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EncryptedBackupCrypto
import app.pixelmark.hylo.core.security.MachineCredentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates snapshot export, in-memory decryption & validation, and staged Merge/Replace restore
 * across Room (`MachineDao`), DataStore repositories, and `CredentialVault`.
 */
@Singleton
class HyloBackupManager @Inject constructor(
    private val machineDao: MachineDao,
    private val preferencesRepository: HyloPreferencesRepository,
    private val quickPhrasesRepository: QuickPhrasesRepository,
    private val messageFavoritesRepository: MessageFavoritesRepository,
    private val routineTemplatesRepository: RoutineTemplatesRepository,
    private val credentialVault: CredentialVault,
    private val crypto: EncryptedBackupCrypto,
) {
    fun observeLocalCounts(): Flow<BackupInventoryCounts> = combine(
        machineDao.observeMachines(),
        quickPhrasesRepository.phrases,
        messageFavoritesRepository.favorites,
        routineTemplatesRepository.templates,
    ) { machines, phrases, favorites, templates ->
        BackupInventoryCounts(
            hostCount = machines.size,
            quickPhraseCount = phrases.size,
            starredMessageCount = favorites.size,
            routineTemplateCount = templates.size,
        )
    }

    suspend fun exportEncryptedBackup(
        includeCredentials: Boolean,
        passphrase: CharArray,
        nowEpochMs: Long = System.currentTimeMillis(),
        appVersionName: String = BuildConfig.VERSION_NAME,
    ): Pair<ByteArray, BackupOperationSummary> {
        var plaintext: ByteArray? = null
        try {
            if (passphrase.size < EncryptedBackupCrypto.MIN_PASSPHRASE_LENGTH) {
                throw IllegalArgumentException(
                    "Passphrase must be at least ${EncryptedBackupCrypto.MIN_PASSPHRASE_LENGTH} characters",
                )
            }
            val machines = machineDao.listMachines()
            val portablePrefs = preferencesRepository.preferences.first().toPortable()
            val quickPhrases = quickPhrasesRepository.phrases.first()
            val starredMessages = messageFavoritesRepository.favorites.first()
            val routineTemplates = routineTemplatesRepository.templates.first()

            val exportedCredentials = if (includeCredentials) {
                buildMap {
                    for (machine in machines) {
                        if (machine.machineId.startsWith(CredentialVault.INTERNAL_KEY_PREFIX)) continue
                        val rawCreds = credentialVault.getCredentials(machine.machineId) ?: continue
                        val sanitized = sanitizeCredentialsForBackup(rawCreds) ?: continue
                        put(machine.machineId, sanitized)
                    }
                }
            } else {
                emptyMap()
            }

            val payload = HyloBackupPayload(
                schemaVersion = HyloBackupPayload.CURRENT_SCHEMA_VERSION,
                createdAtEpochMs = nowEpochMs,
                appVersionName = appVersionName,
                credentialsIncluded = includeCredentials,
                machines = machines.map(BackupMachineRecord::fromEntity),
                preferences = portablePrefs,
                quickPhrases = quickPhrases,
                starredMessages = starredMessages,
                routineTemplates = routineTemplates,
                credentials = exportedCredentials,
            )

            plaintext = HyloJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
            val encryptedArchive = crypto.encrypt(
                plaintext = plaintext,
                passphrase = passphrase,
            )
            val summary = BackupOperationSummary(
                hostCount = payload.machines.size,
                preferencesIncluded = true,
                quickPhraseCount = payload.quickPhrases.size,
                starredMessageCount = payload.starredMessages.size,
                routineTemplateCount = payload.routineTemplates.size,
                credentialCount = payload.credentials.size,
            )
            return encryptedArchive to summary
        } finally {
            passphrase.fill('\u0000')
            plaintext?.fill(0)
        }
    }

    fun validateArchiveHeader(archiveBytes: ByteArray) {
        crypto.validateHeader(archiveBytes)
    }

    /**
     * Decrypts and validates a `.hylo-backup` archive strictly in memory without mutating any
     * local database, DataStore, or vault state.
     */
    fun inspectEncryptedBackup(
        archiveBytes: ByteArray,
        passphrase: CharArray,
    ): ValidatedBackupImport {
        var decrypted: ByteArray? = null
        try {
            decrypted = crypto.decrypt(archiveBytes, passphrase)
            val jsonText = decrypted.toString(Charsets.UTF_8)
            val decoded = try {
                HyloJson.decodeFromString<HyloBackupPayload>(jsonText)
            } catch (ex: SerializationException) {
                throw BackupValidationException("Backup payload is malformed or incompatible", ex)
            } catch (ex: IllegalArgumentException) {
                throw BackupValidationException("Backup payload contains invalid data", ex)
            }

            val validated = validateAndSanitizePayload(decoded)
            val preview = BackupPreview(
                schemaVersion = validated.schemaVersion,
                createdAtEpochMs = validated.createdAtEpochMs,
                appVersionName = validated.appVersionName,
                hostCount = validated.machines.size,
                preferencesIncluded = true,
                quickPhraseCount = validated.quickPhrases.size,
                starredMessageCount = validated.starredMessages.size,
                routineTemplateCount = validated.routineTemplates.size,
                credentialCount = validated.credentials.size,
                credentialsIncluded = validated.credentialsIncluded,
            )
            return ValidatedBackupImport(
                preview = preview,
                payload = validated,
            )
        } finally {
            passphrase.fill('\u0000')
            decrypted?.fill(0)
        }
    }

    /**
     * Applies a pre-validated backup payload to Room, DataStore repositories, and [CredentialVault].
     */
    suspend fun applyBackup(
        validated: ValidatedBackupImport,
        mode: BackupRestoreMode,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): BackupOperationSummary {
        val payload = validated.payload
        val replace = mode == BackupRestoreMode.REPLACE
        val existingMachineIds = if (replace) {
            machineDao.listMachines().map { it.machineId }.toSet()
        } else {
            emptySet()
        }

        // 1. Apply hosts atomically in Room transaction
        val entities = payload.machines.map(BackupMachineRecord::toEntity)
        if (replace) {
            machineDao.replaceAllMachines(entities)
        } else {
            machineDao.mergeMachines(entities)
        }

        // 2. Apply portable preferences atomically in DataStore
        preferencesRepository.restorePortablePreferences(
            portable = payload.preferences,
            replace = replace,
        )

        // 3. Apply libraries atomically in their respective DataStores
        val restoredPhrases = quickPhrasesRepository.restorePhrases(
            imported = payload.quickPhrases,
            replace = replace,
            nowEpochMs = nowEpochMs,
        )
        val restoredFavorites = messageFavoritesRepository.restoreFavorites(
            imported = payload.starredMessages,
            replace = replace,
            nowEpochMs = nowEpochMs,
        )
        val restoredTemplates = routineTemplatesRepository.restoreTemplates(
            imported = payload.routineTemplates,
            replace = replace,
            nowEpochMs = nowEpochMs,
        )

        // 4. Apply host credentials (never importing device-bound inbox push keys)
        val importedMachineIds = entities.map { it.machineId }.toSet()
        if (replace) {
            for (removedMachineId in existingMachineIds - importedMachineIds) {
                credentialVault.deleteCredentials(removedMachineId)
            }
            if (payload.credentialsIncluded) {
                for (machineId in importedMachineIds) {
                    if (machineId !in payload.credentials) {
                        credentialVault.clearAuthTokens(machineId)
                    }
                }
            }
        }

        var restoredCredentials = 0
        if (payload.credentialsIncluded) {
            for ((machineId, creds) in payload.credentials) {
                if (machineId !in importedMachineIds) continue
                val sanitized = sanitizeCredentialsForBackup(creds) ?: continue
                credentialVault.updateCredentials(machineId) { existing ->
                    sanitized.copy(inboxBundle = existing?.inboxBundle)
                }
                restoredCredentials++
            }
        }

        return BackupOperationSummary(
            hostCount = entities.size,
            preferencesIncluded = true,
            quickPhraseCount = restoredPhrases,
            starredMessageCount = restoredFavorites,
            routineTemplateCount = restoredTemplates,
            credentialCount = restoredCredentials,
            mode = mode,
        )
    }

    private fun validateAndSanitizePayload(raw: HyloBackupPayload): HyloBackupPayload {
        if (raw.schemaVersion != HyloBackupPayload.CURRENT_SCHEMA_VERSION) {
            throw BackupValidationException(
                "Unsupported backup schema version: ${raw.schemaVersion}",
            )
        }
        val seenIds = HashSet<String>()
        val validatedMachines = raw.machines.map { machine ->
            val id = machine.machineId.trim()
            val url = machine.baseUrl.trim()
            if (id.isEmpty() || id.startsWith(CredentialVault.INTERNAL_KEY_PREFIX)) {
                throw BackupValidationException("Backup contains a host with an invalid ID")
            }
            if (url.isEmpty() || (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true))) {
                throw BackupValidationException("Backup contains a host with an invalid URL")
            }
            if (!seenIds.add(id)) {
                throw BackupValidationException("Backup contains duplicate host IDs")
            }
            machine.copy(
                machineId = id,
                displayName = machine.displayName.trim().ifBlank { url },
                baseUrl = url,
                authProviderName = machine.authProviderName.trim(),
                activeProfileName = machine.activeProfileName.trim().ifBlank { "default" },
            )
        }

        val validCredentials = if (raw.credentialsIncluded) {
            buildMap {
                for ((machineId, creds) in raw.credentials) {
                    val cleanId = machineId.trim()
                    if (cleanId !in seenIds) continue
                    val sanitized = sanitizeCredentialsForBackup(creds) ?: continue
                    put(cleanId, sanitized)
                }
            }
        } else {
            emptyMap()
        }

        return raw.copy(
            machines = validatedMachines,
            credentials = validCredentials,
        )
    }

    private fun sanitizeCredentialsForBackup(creds: MachineCredentials): MachineCredentials? {
        // Explicitly strip device-bound inboxBundle (push keys, device tokens, etc.)
        val stripped = creds.copy(inboxBundle = null)
        return stripped.takeIf { it.hasAuthCredentials || it.customHeaders.isNotEmpty() }
    }
}
