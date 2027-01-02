package app.pixelmark.hylo.core.security

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thrown when a `.hylo-backup` archive has an invalid magic header, unsupported format version,
 * unsupported KDF algorithm, out-of-range parameters, or truncated envelope.
 */
class BackupFormatException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Thrown when AES-256-GCM authentication fails (wrong passphrase or tampered/corrupted archive).
 */
class BackupAuthenticationException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

data class BackupArchiveHeader(
    val formatVersion: Int,
    val kdfAlgorithmId: Int,
    val iterations: Int,
    val saltLength: Int,
    val ivLength: Int,
    val headerByteLength: Int,
)

/**
 * Passphrase-based authenticated encryption for portable `.hylo-backup` archives.
 *
 * Binary envelope layout:
 * - `[0..7]`   Magic ASCII bytes: `"HYLOBAK1"` (8 bytes)
 * - `[8]`      Format version (`1`, 1 byte unsigned)
 * - `[9]`      KDF algorithm ID (`1` = PBKDF2WithHmacSHA256, 1 byte unsigned)
 * - `[10..13]` PBKDF2 iteration count (4 bytes big-endian signed int)
 * - `[14]`     Salt length in bytes (1 byte unsigned, default 32)
 * - `[15..15+saltLen-1]` Random salt
 * - `[15+saltLen]` IV length in bytes (1 byte unsigned, default 12)
 * - `[16+saltLen..16+saltLen+ivLen-1]` Random GCM IV
 * - `[headerEnd..end]` AES-256-GCM ciphertext + 128-bit authentication tag
 *
 * The entire header (`[0..headerEnd)`) is bound as AES-GCM Associated Authenticated Data (AAD)
 * so any tampering with header metadata causes decryption authentication to fail.
 *
 * Callers should pass a dedicated [CharArray] passphrase; both [encrypt] and [decrypt] zero out
 * the provided passphrase array and derived key bytes immediately in `finally` blocks.
 */
@Singleton
class EncryptedBackupCrypto(
    private val defaultIterations: Int,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    init {
        require(defaultIterations in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) {
            "PBKDF2 iterations must be in $MIN_PBKDF2_ITERATIONS..$MAX_PBKDF2_ITERATIONS"
        }
    }

    @Inject
    constructor() : this(
        defaultIterations = DEFAULT_PBKDF2_ITERATIONS,
        secureRandom = SecureRandom(),
    )

    fun validateHeader(archive: ByteArray): BackupArchiveHeader = parseHeader(archive).header

    fun encrypt(
        plaintext: ByteArray,
        passphrase: CharArray,
    ): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        val iv = ByteArray(IV_BYTES)
        var derivedKey: ByteArray? = null
        try {
            if (passphrase.isEmpty()) {
                throw IllegalArgumentException("Backup passphrase must not be empty")
            }
            secureRandom.nextBytes(salt)
            secureRandom.nextBytes(iv)

            derivedKey = deriveAesKeyBytes(
                passphrase = passphrase,
                salt = salt,
                iterations = defaultIterations,
            )

            val headerLength = FIXED_HEADER_PREFIX_BYTES + salt.size + 1 + iv.size
            val header = ByteArray(headerLength)
            System.arraycopy(MAGIC_BYTES, 0, header, 0, MAGIC_BYTES.size)
            header[8] = FORMAT_VERSION.toByte()
            header[9] = KDF_PBKDF2_HMAC_SHA256.toByte()
            ByteBuffer.wrap(header, 10, 4).putInt(defaultIterations)
            header[14] = salt.size.toByte()
            System.arraycopy(salt, 0, header, 15, salt.size)
            val ivLenOffset = 15 + salt.size
            header[ivLenOffset] = iv.size.toByte()
            System.arraycopy(iv, 0, header, ivLenOffset + 1, iv.size)

            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(derivedKey, KEY_ALGORITHM_AES),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(header)
            val cipherBytes = cipher.doFinal(plaintext)

            val output = ByteArray(header.size + cipherBytes.size)
            System.arraycopy(header, 0, output, 0, header.size)
            System.arraycopy(cipherBytes, 0, output, header.size, cipherBytes.size)
            return output
        } finally {
            passphrase.fill('\u0000')
            derivedKey?.fill(0)
        }
    }

    fun decrypt(
        archive: ByteArray,
        passphrase: CharArray,
    ): ByteArray {
        var derivedKey: ByteArray? = null
        try {
            val parsed = parseHeader(archive)
            if (passphrase.isEmpty()) {
                throw BackupAuthenticationException("Passphrase is required to decrypt backup")
            }

            derivedKey = deriveAesKeyBytes(
                passphrase = passphrase,
                salt = parsed.salt,
                iterations = parsed.header.iterations,
            )

            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(derivedKey, KEY_ALGORITHM_AES),
                GCMParameterSpec(GCM_TAG_BITS, parsed.iv),
            )
            cipher.updateAAD(archive, 0, parsed.header.headerByteLength)
            return try {
                cipher.doFinal(
                    archive,
                    parsed.header.headerByteLength,
                    archive.size - parsed.header.headerByteLength,
                )
            } catch (badTag: AEADBadTagException) {
                throw BackupAuthenticationException(
                    "Incorrect passphrase or corrupted backup file",
                    badTag,
                )
            } catch (sec: GeneralSecurityException) {
                throw BackupAuthenticationException(
                    "Failed to authenticate encrypted backup",
                    sec,
                )
            }
        } finally {
            passphrase.fill('\u0000')
            derivedKey?.fill(0)
        }
    }

    private fun deriveAesKeyBytes(
        passphrase: CharArray,
        salt: ByteArray,
        iterations: Int,
    ): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, AES_KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(KDF_JCA_ALGORITHM)
            return factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private data class ParsedHeader(
        val header: BackupArchiveHeader,
        val salt: ByteArray,
        val iv: ByteArray,
    )

    private fun parseHeader(archive: ByteArray): ParsedHeader {
        if (archive.size < FIXED_HEADER_PREFIX_BYTES + MIN_SALT_BYTES + 1 + MIN_IV_BYTES + GCM_TAG_BYTES) {
            throw BackupFormatException("File is too small to be a valid Hylo backup archive")
        }
        for (i in MAGIC_BYTES.indices) {
            if (archive[i] != MAGIC_BYTES[i]) {
                throw BackupFormatException("Unrecognized backup file header")
            }
        }
        val version = archive[8].toInt() and 0xFF
        if (version != FORMAT_VERSION) {
            throw BackupFormatException("Unsupported backup archive version: $version")
        }
        val kdfId = archive[9].toInt() and 0xFF
        if (kdfId != KDF_PBKDF2_HMAC_SHA256) {
            throw BackupFormatException("Unsupported backup key derivation algorithm: $kdfId")
        }
        val iterations = ByteBuffer.wrap(archive, 10, 4).int
        if (iterations !in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) {
            throw BackupFormatException("Unsupported backup key derivation iteration count")
        }
        val saltLen = archive[14].toInt() and 0xFF
        if (saltLen !in MIN_SALT_BYTES..MAX_SALT_BYTES) {
            throw BackupFormatException("Invalid backup salt length: $saltLen")
        }
        val ivLenOffset = 15 + saltLen
        if (archive.size <= ivLenOffset + 1) {
            throw BackupFormatException("Truncated backup archive header")
        }
        val ivLen = archive[ivLenOffset].toInt() and 0xFF
        if (ivLen !in MIN_IV_BYTES..MAX_IV_BYTES) {
            throw BackupFormatException("Invalid backup IV length: $ivLen")
        }
        val headerEnd = ivLenOffset + 1 + ivLen
        if (archive.size <= headerEnd + GCM_TAG_BYTES) {
            throw BackupFormatException("Backup archive payload is truncated")
        }
        val salt = archive.copyOfRange(15, 15 + saltLen)
        val iv = archive.copyOfRange(ivLenOffset + 1, headerEnd)
        return ParsedHeader(
            header = BackupArchiveHeader(
                formatVersion = version,
                kdfAlgorithmId = kdfId,
                iterations = iterations,
                saltLength = saltLen,
                ivLength = ivLen,
                headerByteLength = headerEnd,
            ),
            salt = salt,
            iv = iv,
        )
    }

    companion object {
        val MAGIC_BYTES: ByteArray = "HYLOBAK1".toByteArray(Charsets.US_ASCII)
        const val FORMAT_VERSION: Int = 1
        const val KDF_PBKDF2_HMAC_SHA256: Int = 1
        const val DEFAULT_PBKDF2_ITERATIONS: Int = 210_000
        const val MIN_PBKDF2_ITERATIONS: Int = 1_000
        const val MAX_PBKDF2_ITERATIONS: Int = 2_000_000
        const val MIN_PASSPHRASE_LENGTH: Int = 8
        const val SALT_BYTES: Int = 32
        const val IV_BYTES: Int = 12

        private const val MIN_SALT_BYTES: Int = 16
        private const val MAX_SALT_BYTES: Int = 64
        private const val MIN_IV_BYTES: Int = 12
        private const val MAX_IV_BYTES: Int = 16
        private const val FIXED_HEADER_PREFIX_BYTES: Int = 15
        private const val AES_KEY_BITS: Int = 256
        private const val GCM_TAG_BITS: Int = 128
        private const val GCM_TAG_BYTES: Int = 16
        private const val KEY_ALGORITHM_AES: String = "AES"
        private const val AES_GCM_TRANSFORMATION: String = "AES/GCM/NoPadding"
        private const val KDF_JCA_ALGORITHM: String = "PBKDF2WithHmacSHA256"
    }
}
