package app.pixelmark.hylo.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

fun interface VaultSecretKeyProvider {
    fun getOrCreateSecretKey(): SecretKey

    fun deleteSecretKey() = Unit
}

/**
 * Obtains or generates a 256-bit hardware-backed (where supported) AES-GCM master key in `AndroidKeyStore`.
 */
class AndroidKeyStoreSecretKeyProvider(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : VaultSecretKeyProvider {

    @Synchronized
    override fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply {
            load(null)
        }
        val existing = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            return existing.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE_PROVIDER,
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    @Synchronized
    override fun deleteSecretKey() {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply {
            load(null)
        }
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "hylo_credential_vault_master_v1"
    }
}

@Serializable
private data class EncryptedVaultPayload(
    val machines: Map<String, MachineCredentials> = emptyMap(),
)

/**
 * Encrypts per-machine secrets with a 256-bit AES/GCM/NoPadding Keystore key into `noBackupFilesDir` (`D12`).
 *
 * File binary envelope:
 * `[1 byte: envelopeVersion = 1][1 byte: ivLength][ivLength bytes: IV][remaining bytes: AES-GCM ciphertext + 128-bit auth tag]`
 */
@Singleton
class KeystoreCredentialVault(
    private val storageFile: File,
    private val secretKeyProvider: VaultSecretKeyProvider = AndroidKeyStoreSecretKeyProvider(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CredentialVault {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        storageFile = File(context.noBackupFilesDir, DEFAULT_VAULT_FILE_NAME),
        secretKeyProvider = AndroidKeyStoreSecretKeyProvider(),
        ioDispatcher = Dispatchers.IO,
    )

    private val mutex = Mutex()
    private var cachedMachines: Map<String, MachineCredentials>? = null

    override suspend fun getCredentials(machineId: String): MachineCredentials? =
        mutex.withLock {
            withContext(ioDispatcher) {
                readAllLocked()[machineId]
            }
        }

    override suspend fun saveCredentials(machineId: String, credentials: MachineCredentials) {
        mutateLocked { map ->
            map[machineId] = credentials
        }
    }

    override suspend fun updateCredentials(
        machineId: String,
        transform: (MachineCredentials?) -> MachineCredentials?,
    ) {
        mutateLocked { map ->
            val previous = map[machineId]
            val updated = transform(previous)
            if (updated == null) {
                if (previous != null) {
                    map.remove(machineId)
                }
            } else {
                map[machineId] = updated
            }
        }
    }

    override suspend fun saveNativeTokens(
        machineId: String,
        accessToken: String,
        refreshToken: String,
        expiresAtEpochSeconds: Long?,
        provider: String?,
        userId: String?,
    ) {
        updateCredentials(machineId) { existing ->
            MachineCredentials(
                accessToken = accessToken,
                refreshToken = refreshToken,
                sessionToken = null,
                expiresAtEpochSeconds = expiresAtEpochSeconds,
                provider = provider ?: existing?.provider,
                userId = userId ?: existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
            )
        }
    }

    override suspend fun saveSessionToken(
        machineId: String,
        sessionToken: String,
    ) {
        mutateLocked { map ->
            val existing = map[machineId]
            map[machineId] = MachineCredentials(
                accessToken = null,
                refreshToken = null,
                sessionToken = sessionToken,
                expiresAtEpochSeconds = null,
                provider = "session-token",
                userId = existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
            )
        }
    }

    override suspend fun saveCustomHeaders(
        machineId: String,
        customHeaders: Map<String, String>,
    ) {
        mutateLocked { map ->
            val existing = map[machineId] ?: MachineCredentials()
            map[machineId] = existing.copy(customHeaders = customHeaders.toMap())
        }
    }

    override suspend fun clearAuthTokens(machineId: String) {
        mutateLocked { map ->
            val existing = map[machineId] ?: return@mutateLocked
            if (existing.customHeaders.isEmpty()) {
                map.remove(machineId)
            } else {
                map[machineId] = MachineCredentials(customHeaders = existing.customHeaders)
            }
        }
    }

    override suspend fun deleteCredentials(machineId: String) {
        mutateLocked { map ->
            map.remove(machineId)
            if (!machineId.startsWith(CredentialVault.INTERNAL_KEY_PREFIX)) {
                map.remove(CredentialVault.inboxVaultKey(machineId))
            }
        }
    }

    private suspend fun mutateLocked(
        transform: (MutableMap<String, MachineCredentials>) -> Unit,
    ) {
        mutex.withLock {
            withContext(ioDispatcher) {
                val current = readAllLocked().toMutableMap()
                transform(current)
                writeAllLocked(current)
            }
        }
    }

    private fun readAllLocked(): Map<String, MachineCredentials> {
        cachedMachines?.let { return it }
        if (!storageFile.exists()) {
            return emptyMap<String, MachineCredentials>().also { cachedMachines = it }
        }
        val envelope = storageFile.readBytes()
        if (envelope.isEmpty()) {
            return emptyMap<String, MachineCredentials>().also { cachedMachines = it }
        }
        return try {
            if (envelope.size < MIN_ENVELOPE_BYTES) {
                throw GeneralSecurityException("Truncated credential vault envelope (${envelope.size} bytes)")
            }

            val version = envelope[0].toInt() and 0xFF
            if (version != ENVELOPE_VERSION) {
                throw GeneralSecurityException("Unsupported credential vault version: $version")
            }

            val ivLength = envelope[1].toInt() and 0xFF
            if (ivLength !in 12..16 || envelope.size <= 2 + ivLength + GCM_TAG_BYTES) {
                throw GeneralSecurityException("Malformed credential vault IV length: $ivLength")
            }

            val iv = envelope.copyOfRange(2, 2 + ivLength)
            val cipherBytes = envelope.copyOfRange(2 + ivLength, envelope.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKeyProvider.getOrCreateSecretKey(),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(VAULT_AAD)
            val plaintext = cipher.doFinal(cipherBytes)
            val decoded = HyloJson.decodeFromString<EncryptedVaultPayload>(plaintext.toString(Charsets.UTF_8))
            decoded.machines.toMap().also { cachedMachines = it }
        } catch (_: GeneralSecurityException) {
            recoverCorruptVaultLocked()
        } catch (_: SerializationException) {
            recoverCorruptVaultLocked()
        } catch (_: IllegalArgumentException) {
            recoverCorruptVaultLocked()
        }
    }

    private fun recoverCorruptVaultLocked(): Map<String, MachineCredentials> {
        runCatching { storageFile.delete() }
        runCatching { secretKeyProvider.deleteSecretKey() }
        return emptyMap<String, MachineCredentials>().also { cachedMachines = it }
    }

    private fun writeAllLocked(machines: Map<String, MachineCredentials>) {
        val parent = storageFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }

        if (machines.isEmpty()) {
            if (storageFile.exists()) {
                storageFile.delete()
            }
            cachedMachines = emptyMap()
            return
        }

        val serialized = HyloJson.encodeToString(EncryptedVaultPayload(machines = machines))
            .toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        // Let JCA/AndroidKeyStore generate a fresh random IV per encryption (required by AndroidKeyStore).
        cipher.init(Cipher.ENCRYPT_MODE, secretKeyProvider.getOrCreateSecretKey())
        cipher.updateAAD(VAULT_AAD)
        val iv = cipher.iv
            ?: throw GeneralSecurityException("AES/GCM cipher failed to supply an IV")
        val cipherBytes = cipher.doFinal(serialized)

        val envelope = ByteArray(2 + iv.size + cipherBytes.size)
        envelope[0] = ENVELOPE_VERSION.toByte()
        envelope[1] = iv.size.toByte()
        System.arraycopy(iv, 0, envelope, 2, iv.size)
        System.arraycopy(cipherBytes, 0, envelope, 2 + iv.size, cipherBytes.size)

        val tempFile = File(storageFile.parentFile, "${storageFile.name}.tmp")
        FileOutputStream(tempFile).use { fos ->
            fos.write(envelope)
            fos.fd.sync()
        }
        try {
            try {
                Files.move(
                    tempFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (moveEx: Throwable) {
            runCatching { tempFile.delete() }
            throw moveEx
        }
        cachedMachines = machines.toMap()
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val ENVELOPE_VERSION = 1
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val MIN_ENVELOPE_BYTES = 2 + 12 + GCM_TAG_BYTES
        private val VAULT_AAD = "hylo-credential-vault-v1".toByteArray(Charsets.UTF_8)
        const val DEFAULT_VAULT_FILE_NAME = "hylo_credentials_v1.enc"
    }
}
