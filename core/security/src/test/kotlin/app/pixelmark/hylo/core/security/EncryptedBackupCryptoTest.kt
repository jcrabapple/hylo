package app.pixelmark.hylo.core.security

import java.security.SecureRandom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EncryptedBackupCryptoTest {

    private val crypto = EncryptedBackupCrypto(
        defaultIterations = 2_000,
        secureRandom = SecureRandom(),
    )

    @Test
    fun roundTripEncryptAndDecryptProducesOpaqueCiphertextAndZeroesPassphrase() {
        val secretPayload = """{"baseUrl":"https://gateway.example.internal","token":"sk-live-secret-987654"}"""
            .toByteArray(Charsets.UTF_8)
        val encryptPassphrase = "correct-horse-battery-staple".toCharArray()

        val archive = crypto.encrypt(secretPayload, encryptPassphrase)

        // Passphrase array must be zeroed immediately after encryption
        assertTrue(encryptPassphrase.all { it == '\u0000' })

        // Header must be valid and parseable
        val header = crypto.validateHeader(archive)
        assertEquals(EncryptedBackupCrypto.FORMAT_VERSION, header.formatVersion)
        assertEquals(EncryptedBackupCrypto.KDF_PBKDF2_HMAC_SHA256, header.kdfAlgorithmId)
        assertEquals(2_000, header.iterations)
        assertEquals(EncryptedBackupCrypto.SALT_BYTES, header.saltLength)
        assertEquals(EncryptedBackupCrypto.IV_BYTES, header.ivLength)

        // Ciphertext must contain zero readable plaintext strings
        val rawString = String(archive, Charsets.ISO_8859_1)
        assertTrue(rawString.startsWith("HYLOBAK1"))
        assertFalse(rawString.contains("gateway.example.internal"))
        assertFalse(rawString.contains("sk-live-secret-987654"))

        val decryptPassphrase = "correct-horse-battery-staple".toCharArray()
        val decrypted = crypto.decrypt(archive, decryptPassphrase)
        assertTrue(decryptPassphrase.all { it == '\u0000' })
        assertArrayEquals(secretPayload, decrypted)
    }

    @Test
    fun wrongPassphraseThrowsBackupAuthenticationExceptionAndZeroesPassphrase() {
        val archive = crypto.encrypt(
            plaintext = "hylo-secret-backup-content".toByteArray(Charsets.UTF_8),
            passphrase = "strong-passphrase-1".toCharArray(),
        )

        val wrongPass = "wrong-passphrase-2".toCharArray()
        try {
            crypto.decrypt(archive, wrongPass)
            fail("Expected BackupAuthenticationException")
        } catch (_: BackupAuthenticationException) {
            // Expected
        }
        assertTrue(wrongPass.all { it == '\u0000' })
    }

    @Test
    fun tamperedCiphertextOrHeaderFailsAuthentication() {
        val archive = crypto.encrypt(
            plaintext = "sensitive-json-payload".toByteArray(Charsets.UTF_8),
            passphrase = "passphrase-for-tamper-test".toCharArray(),
        )

        // Flip a bit in the ciphertext
        val tamperedBody = archive.copyOf()
        tamperedBody[tamperedBody.lastIndex] = (tamperedBody[tamperedBody.lastIndex].toInt() xor 0x01).toByte()
        try {
            crypto.decrypt(tamperedBody, "passphrase-for-tamper-test".toCharArray())
            fail("Expected BackupAuthenticationException on tampered ciphertext")
        } catch (_: BackupAuthenticationException) {
            // Expected
        }

        // Flip a bit in the salt (bound via AAD)
        val tamperedHeader = archive.copyOf()
        tamperedHeader[16] = (tamperedHeader[16].toInt() xor 0x01).toByte()
        try {
            crypto.decrypt(tamperedHeader, "passphrase-for-tamper-test".toCharArray())
            fail("Expected BackupAuthenticationException on tampered salt")
        } catch (_: BackupAuthenticationException) {
            // Expected
        }
    }

    @Test
    fun invalidMagicOrTruncatedArchiveThrowsBackupFormatException() {
        try {
            crypto.validateHeader("NOT_A_HYLO_BACKUP_FILE_AT_ALL_01234567890123456789".toByteArray())
            fail("Expected BackupFormatException for invalid magic")
        } catch (_: BackupFormatException) {
            // Expected
        }

        try {
            crypto.validateHeader(ByteArray(10))
            fail("Expected BackupFormatException for truncated file")
        } catch (_: BackupFormatException) {
            // Expected
        }
    }
}
