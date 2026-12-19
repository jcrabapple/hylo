package app.pixelmark.hylo.core.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class KeystoreCredentialVaultTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun generateAesKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun corruptVaultFile_recoversDeletesFileAndKeyAndAllowsSubsequentSave() = runTest {
        val vaultFile = File(tempFolder.newFolder("vault_corrupt"), "hylo_credentials_v1.enc")
        vaultFile.writeBytes(byteArrayOf(0x01, 0x0C, 0x7F, 0x42, 0x11))

        val key = generateAesKey()
        val deleteKeyCalls = AtomicInteger(0)
        val keyProvider = object : VaultSecretKeyProvider {
            override fun getOrCreateSecretKey(): SecretKey = key
            override fun deleteSecretKey() {
                deleteKeyCalls.incrementAndGet()
            }
        }

        val vault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = keyProvider,
        )

        assertNull(vault.getCredentials("machine-1"))
        assertFalse("Corrupted vault file must be deleted", vaultFile.exists())
        assertEquals(1, deleteKeyCalls.get())

        vault.saveNativeTokens(
            machineId = "machine-1",
            accessToken = "at_fresh",
            refreshToken = "rt_fresh",
            provider = "nous",
            userId = "u1",
        )
        val reloaded = vault.getCredentials("machine-1")
        assertEquals("at_fresh", reloaded?.accessToken)
        assertEquals("rt_fresh", reloaded?.refreshToken)
        assertTrue(vaultFile.exists())
    }

    @Test
    fun keyMismatch_recoversFromAeadBadTagAndAllowsResave() = runTest {
        val vaultFile = File(tempFolder.newFolder("vault_mismatch"), "hylo_credentials_v1.enc")
        val oldKey = generateAesKey()
        val newKey = generateAesKey()

        val oldVault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { oldKey },
        )
        oldVault.saveNativeTokens(
            machineId = "machine-2",
            accessToken = "at_old",
            refreshToken = "rt_old",
        )
        assertTrue(vaultFile.exists())

        val deleteKeyCalls = AtomicInteger(0)
        val newProvider = object : VaultSecretKeyProvider {
            override fun getOrCreateSecretKey(): SecretKey = newKey
            override fun deleteSecretKey() {
                deleteKeyCalls.incrementAndGet()
            }
        }
        val newVault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = newProvider,
        )

        assertNull(newVault.getCredentials("machine-2"))
        assertFalse("Unreadable vault file must be deleted after key mismatch", vaultFile.exists())
        assertEquals(1, deleteKeyCalls.get())

        newVault.saveNativeTokens(
            machineId = "machine-2",
            accessToken = "at_reauthed",
            refreshToken = "rt_reauthed",
        )
        assertEquals("at_reauthed", newVault.getCredentials("machine-2")?.accessToken)
    }

    @Test
    fun getCredentials_hitsInMemoryCacheWithoutRedecrypting() = runTest {
        val vaultFile = File(tempFolder.newFolder("vault_cache"), "hylo_credentials_v1.enc")
        val key = generateAesKey()

        val seedVault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )
        seedVault.saveNativeTokens(
            machineId = "machine-cache",
            accessToken = "at_cached",
            refreshToken = "rt_cached",
        )

        val keyLookups = AtomicInteger(0)
        val cachedVault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = {
                keyLookups.incrementAndGet()
                key
            },
        )

        // First read decrypts from disk once.
        assertEquals("at_cached", cachedVault.getCredentials("machine-cache")?.accessToken)
        assertEquals(1, keyLookups.get())

        // Subsequent reads hit the in-memory cache without re-decrypting.
        repeat(5) {
            assertEquals("at_cached", cachedVault.getCredentials("machine-cache")?.accessToken)
        }
        assertEquals(1, keyLookups.get())

        // Write updates cache directly (one encryption lookup, then reads remain cached).
        cachedVault.saveNativeTokens(
            machineId = "machine-cache",
            accessToken = "at_rotated",
            refreshToken = "rt_rotated",
        )
        assertEquals(2, keyLookups.get())
        repeat(3) {
            assertEquals("at_rotated", cachedVault.getCredentials("machine-cache")?.accessToken)
        }
        assertEquals(2, keyLookups.get())
    }

    @Test
    fun updateCredentials_isAtomicUnderConcurrentReadModifyWrite() = runBlocking {
        val vaultFile = File(tempFolder.newFolder("vault_atomic"), "hylo_credentials_v1.enc")
        val key = generateAesKey()
        val vault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )

        vault.saveNousPortalCredentials(
            accessToken = "at_init",
            refreshToken = "rt_init",
            expiresAtEpochSeconds = 1_700_000_000L,
            portalBaseUrl = "https://portal.example.com",
            userId = "user-1",
            accountLabel = "Jason",
            orgId = "org-0",
            orgName = "Org 0",
            scope = "openid",
        )

        coroutineScope {
            launch(Dispatchers.Default) {
                repeat(15) { i ->
                    vault.updateCredentials(CredentialVault.NOUS_PORTAL_ACCOUNT_KEY) { existing ->
                        Thread.sleep(3)
                        existing?.copy(
                            accessToken = "at_$i",
                            refreshToken = "rt_$i",
                        )
                    }
                }
            }
            launch(Dispatchers.Default) {
                repeat(15) { i ->
                    Thread.sleep(2)
                    vault.updateNousPortalOrg(
                        orgId = "org-$i",
                        orgName = "Org $i",
                    )
                }
            }
        }

        val finalCreds = vault.getNousPortalCredentials()
        assertEquals("at_14", finalCreds?.accessToken)
        assertEquals("rt_14", finalCreds?.refreshToken)
        assertEquals("org-14", finalCreds?.orgId)
        assertEquals("Org 14", finalCreds?.orgName)

        vault.updateCredentials(CredentialVault.NOUS_PORTAL_ACCOUNT_KEY) { null }
        assertNull(vault.getNousPortalCredentials())
    }
}
