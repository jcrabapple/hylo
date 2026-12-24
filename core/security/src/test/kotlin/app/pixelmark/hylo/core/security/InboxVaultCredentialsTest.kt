package app.pixelmark.hylo.core.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class InboxVaultCredentialsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun generateAesKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun inMemoryVault_inboxLifecycleAndPerMachineIsolation() = runTest {
        val vault = InMemoryCredentialVault()

        assertNull(vault.getInboxCredentials("machine-a"))
        assertNull(vault.getInboxCredentials("machine-b"))

        // Safe no-ops on missing machine
        vault.clearInboxCfAccess("machine-a")
        vault.clearInboxPushKeys("machine-a")
        vault.deleteInboxCredentials("machine-a")
        assertNull(vault.getInboxCredentials("machine-a"))

        val pushKeysA = InboxPushKeyMaterial(
            privateKeyPkcs8Base64 = "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQg_PRIVATE_A",
            publicKeyRawBase64 = "BPubKeyRawBase64MachineA",
            authSecretBase64 = "AuthSecretBase64MachineA",
        )
        val pushKeysB = InboxPushKeyMaterial(
            privateKeyPkcs8Base64 = "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQg_PRIVATE_B",
            publicKeyRawBase64 = "BPubKeyRawBase64MachineB",
            authSecretBase64 = "AuthSecretBase64MachineB",
        )

        vault.saveInboxDeviceToken("machine-a", "dev_tok_a_v1")
        vault.saveInboxCfAccess("machine-a", "cf-id-a", "cf-secret-a-v1")
        vault.saveInboxPushKeys("machine-a", pushKeysA)

        vault.saveInboxDeviceToken("machine-b", "dev_tok_b_v1")
        vault.saveInboxCfAccess("machine-b", "cf-id-b", "cf-secret-b-v1")
        vault.saveInboxPushKeys("machine-b", pushKeysB)

        // Gateway credentials remain untouched/isolated from namespaced inbox entries
        assertNull(vault.getCredentials("machine-a"))
        assertNull(vault.getCredentials("machine-b"))

        val bundleA = vault.getInboxCredentials("machine-a")
        assertEquals("dev_tok_a_v1", bundleA?.deviceToken)
        assertEquals(InboxCfAccessCredentials("cf-id-a", "cf-secret-a-v1"), bundleA?.cfAccess)
        assertEquals(pushKeysA, bundleA?.pushKeys)

        val bundleB = vault.getInboxCredentials("machine-b")
        assertEquals("dev_tok_b_v1", bundleB?.deviceToken)
        assertEquals(InboxCfAccessCredentials("cf-id-b", "cf-secret-b-v1"), bundleB?.cfAccess)
        assertEquals(pushKeysB, bundleB?.pushKeys)

        // Update machine-a fields individually; machine-b remains strictly isolated
        val rotatedPushKeysA = pushKeysA.copy(
            privateKeyPkcs8Base64 = "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQg_PRIVATE_A_V2",
            authSecretBase64 = "AuthSecretBase64MachineA_V2",
        )
        vault.saveInboxDeviceToken("machine-a", "dev_tok_a_v2")
        vault.saveInboxCfAccess("machine-a", "cf-id-a-v2", "cf-secret-a-v2")
        vault.saveInboxPushKeys("machine-a", rotatedPushKeysA)

        val updatedA = vault.getInboxCredentials("machine-a")
        assertEquals("dev_tok_a_v2", updatedA?.deviceToken)
        assertEquals(InboxCfAccessCredentials("cf-id-a-v2", "cf-secret-a-v2"), updatedA?.cfAccess)
        assertEquals(rotatedPushKeysA, updatedA?.pushKeys)
        assertEquals(bundleB, vault.getInboxCredentials("machine-b"))

        // Clear CF-Access on machine-a preserves device token & push keys
        vault.clearInboxCfAccess("machine-a")
        val afterClearCf = vault.getInboxCredentials("machine-a")
        assertEquals("dev_tok_a_v2", afterClearCf?.deviceToken)
        assertNull(afterClearCf?.cfAccess)
        assertEquals(rotatedPushKeysA, afterClearCf?.pushKeys)
        assertEquals(bundleB, vault.getInboxCredentials("machine-b"))

        // Clear push keys on machine-a preserves device token
        vault.clearInboxPushKeys("machine-a")
        val afterClearPush = vault.getInboxCredentials("machine-a")
        assertEquals("dev_tok_a_v2", afterClearPush?.deviceToken)
        assertNull(afterClearPush?.cfAccess)
        assertNull(afterClearPush?.pushKeys)

        // Delete machine-a inbox credentials leaves machine-b untouched
        vault.deleteInboxCredentials("machine-a")
        assertNull(vault.getInboxCredentials("machine-a"))
        assertNull(vault.getCredentials(CredentialVault.inboxVaultKey("machine-a")))
        assertEquals(bundleB, vault.getInboxCredentials("machine-b"))

        // Clearing every populated field purges the underlying namespaced entry
        vault.saveInboxCfAccess("machine-c", "cf-id-c", "cf-secret-c")
        vault.saveInboxPushKeys("machine-c", pushKeysA)
        vault.clearInboxCfAccess("machine-c")
        assertNotNull(vault.getInboxCredentials("machine-c"))
        vault.clearInboxPushKeys("machine-c")
        assertNull(vault.getInboxCredentials("machine-c"))
        assertNull(vault.getCredentials(CredentialVault.inboxVaultKey("machine-c")))
    }

    @Test
    fun keystoreVault_encryptsInboxSecretsAtRestAndReloadsCleanly() = runTest {
        val vaultFile = File(tempFolder.newFolder("inbox_vault"), "hylo_credentials_v1.enc")
        val key = generateAesKey()

        val rawDeviceToken = "hylo_inbox_device_token_super_secret_9911"
        val rawCfSecret = "cf_access_client_secret_value_8822"
        val rawPrivateKey = "pkcs8_ecdh_p256_private_key_secret_7733"
        val rawAuthSecret = "webpush_16byte_auth_secret_6644"
        val pushKeys = InboxPushKeyMaterial(
            privateKeyPkcs8Base64 = rawPrivateKey,
            publicKeyRawBase64 = "BPublicKeyUncompressedRaw5566",
            authSecretBase64 = rawAuthSecret,
        )

        val writer = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )
        writer.saveInboxDeviceToken("machine-1", rawDeviceToken)
        writer.saveInboxCfAccess("machine-1", "cf-client-id-1", rawCfSecret)
        writer.saveInboxPushKeys("machine-1", pushKeys)

        assertTrue("Encrypted vault file must exist on disk", vaultFile.exists())
        val rawDiskText = vaultFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse("Vault leaked deviceToken in plaintext", rawDiskText.contains(rawDeviceToken))
        assertFalse("Vault leaked CF-Access clientSecret in plaintext", rawDiskText.contains(rawCfSecret))
        assertFalse("Vault leaked push privateKey in plaintext", rawDiskText.contains(rawPrivateKey))
        assertFalse("Vault leaked push authSecret in plaintext", rawDiskText.contains(rawAuthSecret))

        val reader = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )
        val reloaded = reader.getInboxCredentials("machine-1")
        assertEquals(rawDeviceToken, reloaded?.deviceToken)
        assertEquals(InboxCfAccessCredentials("cf-client-id-1", rawCfSecret), reloaded?.cfAccess)
        assertEquals(pushKeys, reloaded?.pushKeys)

        reader.clearInboxCfAccess("machine-1")
        val readerAfterClear = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )
        val afterClear = readerAfterClear.getInboxCredentials("machine-1")
        assertEquals(rawDeviceToken, afterClear?.deviceToken)
        assertNull(afterClear?.cfAccess)
        assertEquals(pushKeys, afterClear?.pushKeys)
    }

    @Test
    fun toString_redactsAllSecretsAcrossInboxAndMachineCredentialModels() {
        val rawAccess = "gw_access_secret_aaa"
        val rawRefresh = "gw_refresh_secret_bbb"
        val rawSession = "gw_session_secret_ccc"
        val rawHeaderSecret = "gw_header_secret_ddd"
        val rawDeviceToken = "inbox_device_token_eee"
        val rawCfClientId = "cf_client_id_public_123"
        val rawCfSecret = "inbox_cf_client_secret_fff"
        val rawPrivateKey = "inbox_pkcs8_private_key_ggg"
        val rawPublicKey = "inbox_raw_public_key_456"
        val rawAuthSecret = "inbox_push_auth_secret_hhh"

        val cfAccess = InboxCfAccessCredentials(
            clientId = rawCfClientId,
            clientSecret = rawCfSecret,
        )
        val cfRendered = cfAccess.toString()
        assertTrue(cfRendered.contains("[REDACTED]"))
        assertTrue(cfRendered.contains(rawCfClientId))
        assertFalse(cfRendered.contains(rawCfSecret))

        val pushKeys = InboxPushKeyMaterial(
            privateKeyPkcs8Base64 = rawPrivateKey,
            publicKeyRawBase64 = rawPublicKey,
            authSecretBase64 = rawAuthSecret,
        )
        val pushRendered = pushKeys.toString()
        assertTrue(pushRendered.contains("[REDACTED]"))
        assertTrue(pushRendered.contains(rawPublicKey))
        assertFalse(pushRendered.contains(rawPrivateKey))
        assertFalse(pushRendered.contains(rawAuthSecret))

        val bundle = InboxVaultBundle(
            deviceToken = rawDeviceToken,
            cfAccess = cfAccess,
            pushKeys = pushKeys,
        )
        val bundleRendered = bundle.toString()
        assertTrue(bundleRendered.contains("[REDACTED]"))
        assertFalse(bundleRendered.contains(rawDeviceToken))
        assertFalse(bundleRendered.contains(rawCfSecret))
        assertFalse(bundleRendered.contains(rawPrivateKey))
        assertFalse(bundleRendered.contains(rawAuthSecret))

        val machineCreds = MachineCredentials(
            accessToken = rawAccess,
            refreshToken = rawRefresh,
            sessionToken = rawSession,
            customHeaders = mapOf("X-Secret" to rawHeaderSecret),
            inboxBundle = bundle,
        )
        val machineRendered = machineCreds.toString()
        assertTrue(machineRendered.contains("inboxBundle=[REDACTED]"))
        assertFalse(machineRendered.contains(rawAccess))
        assertFalse(machineRendered.contains(rawRefresh))
        assertFalse(machineRendered.contains(rawSession))
        assertFalse(machineRendered.contains(rawHeaderSecret))
        assertFalse(machineRendered.contains(rawDeviceToken))
        assertFalse(machineRendered.contains(rawCfSecret))
        assertFalse(machineRendered.contains(rawPrivateKey))
        assertFalse(machineRendered.contains(rawAuthSecret))
    }

    @Test
    fun deleteCredentials_inMemoryVault_purgesPairedInboxSecretsOnlyForTargetMachine() = runTest {
        val vault = InMemoryCredentialVault()
        val pushKeys = InboxPushKeyMaterial("priv-k", "pub-k", "auth-s")

        vault.saveNativeTokens("machine-a", "at-a", "rt-a")
        vault.saveInboxDeviceToken("machine-a", "inbox-tok-a")
        vault.saveInboxCfAccess("machine-a", "cf-a", "cf-sec-a")
        vault.saveInboxPushKeys("machine-a", pushKeys)

        vault.saveNativeTokens("machine-b", "at-b", "rt-b")
        vault.saveInboxDeviceToken("machine-b", "inbox-tok-b")

        vault.saveInboxDeviceToken("machine-inbox-only", "inbox-tok-only")

        vault.saveNousPortalCredentials(
            accessToken = "portal-at",
            refreshToken = "portal-rt",
            expiresAtEpochSeconds = 1_800_000_000L,
            portalBaseUrl = "https://portal.example.com",
            userId = "u-1",
            accountLabel = "Jason",
            orgId = "org-1",
            orgName = "Org",
            scope = "openid",
        )

        // Deleting inbox credentials alone must NOT delete machine-a's gateway credentials
        vault.deleteInboxCredentials("machine-a")
        assertNull(vault.getInboxCredentials("machine-a"))
        assertEquals("at-a", vault.getCredentials("machine-a")?.accessToken)

        // Re-populate inbox secrets, then delete the machine itself -> cascades to inbox secrets
        vault.saveInboxDeviceToken("machine-a", "inbox-tok-a-recreated")
        vault.deleteCredentials("machine-a")

        assertNull(vault.getCredentials("machine-a"))
        assertNull(vault.getInboxCredentials("machine-a"))
        assertNull(vault.getCredentials(CredentialVault.inboxVaultKey("machine-a")))

        // Other machines and portal account are completely unaffected
        assertEquals("at-b", vault.getCredentials("machine-b")?.accessToken)
        assertEquals("inbox-tok-b", vault.getInboxCredentials("machine-b")?.deviceToken)
        assertEquals("portal-at", vault.getNousPortalCredentials()?.accessToken)

        // Deleting a machine that only had inbox secrets still purges its inbox entry
        vault.deleteCredentials("machine-inbox-only")
        assertNull(vault.getInboxCredentials("machine-inbox-only"))
    }

    @Test
    fun deleteCredentials_keystoreVault_purgesPairedInboxSecretsAndRemovesEmptyVaultFile() = runTest {
        val vaultFile = File(tempFolder.newFolder("inbox_cascade"), "hylo_credentials_v1.enc")
        val key = generateAesKey()

        val vault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )
        val pushKeys = InboxPushKeyMaterial("priv-ks", "pub-ks", "auth-ks")

        vault.saveNativeTokens("machine-a", "at-a", "rt-a")
        vault.saveInboxDeviceToken("machine-a", "inbox-tok-a")
        vault.saveInboxCfAccess("machine-a", "cf-a", "cf-sec-a")
        vault.saveInboxPushKeys("machine-a", pushKeys)

        vault.saveNativeTokens("machine-b", "at-b", "rt-b")
        vault.saveInboxDeviceToken("machine-b", "inbox-tok-b")

        vault.deleteCredentials("machine-a")

        val reloaded = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )
        assertNull(reloaded.getCredentials("machine-a"))
        assertNull(reloaded.getInboxCredentials("machine-a"))
        assertNull(reloaded.getCredentials(CredentialVault.inboxVaultKey("machine-a")))
        assertEquals("at-b", reloaded.getCredentials("machine-b")?.accessToken)
        assertEquals("inbox-tok-b", reloaded.getInboxCredentials("machine-b")?.deviceToken)

        // Deleting the last remaining machine leaves zero orphaned entries and removes the file
        reloaded.deleteCredentials("machine-b")
        assertNull(reloaded.getCredentials("machine-b"))
        assertNull(reloaded.getInboxCredentials("machine-b"))
        assertFalse("Vault file should be removed once all machine and inbox secrets are deleted", vaultFile.exists())
    }

    @Test
    fun keystoreVault_concurrentInboxMutations_doNotClobberFields() = runBlocking {
        val vaultFile = File(tempFolder.newFolder("inbox_concurrent"), "hylo_credentials_v1.enc")
        val key = generateAesKey()
        val vault = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { key },
        )

        coroutineScope {
            launch(Dispatchers.Default) {
                repeat(10) { i ->
                    vault.saveInboxDeviceToken("machine-sync", "tok-$i")
                }
            }
            launch(Dispatchers.Default) {
                repeat(10) { i ->
                    vault.saveInboxCfAccess("machine-sync", "id-$i", "sec-$i")
                }
            }
            launch(Dispatchers.Default) {
                repeat(10) { i ->
                    vault.saveInboxPushKeys(
                        "machine-sync",
                        InboxPushKeyMaterial("priv-$i", "pub-$i", "auth-$i"),
                    )
                }
            }
        }

        val finalBundle = vault.getInboxCredentials("machine-sync")
        assertEquals("tok-9", finalBundle?.deviceToken)
        assertEquals(InboxCfAccessCredentials("id-9", "sec-9"), finalBundle?.cfAccess)
        assertEquals(InboxPushKeyMaterial("priv-9", "pub-9", "auth-9"), finalBundle?.pushKeys)
    }

    @Test
    fun minimalCustomCredentialVaultFake_worksWithDefaultInboxMethods() = runTest {
        val fake = object : CredentialVault {
            private val entries = LinkedHashMap<String, MachineCredentials>()

            override suspend fun getCredentials(machineId: String): MachineCredentials? =
                entries[machineId]

            override suspend fun saveCredentials(machineId: String, credentials: MachineCredentials) {
                entries[machineId] = credentials
            }

            override suspend fun saveNativeTokens(
                machineId: String,
                accessToken: String,
                refreshToken: String,
                expiresAtEpochSeconds: Long?,
                provider: String?,
                userId: String?,
            ) = Unit

            override suspend fun saveSessionToken(machineId: String, sessionToken: String) = Unit

            override suspend fun saveCustomHeaders(
                machineId: String,
                customHeaders: Map<String, String>,
            ) = Unit

            override suspend fun clearAuthTokens(machineId: String) = Unit

            override suspend fun deleteCredentials(machineId: String) {
                entries.remove(machineId)
            }
        }

        val keys = InboxPushKeyMaterial("p", "u", "a")
        fake.saveInboxDeviceToken("m1", "dt1")
        fake.saveInboxCfAccess("m1", "cid1", "csec1")
        fake.saveInboxPushKeys("m1", keys)

        assertEquals(
            InboxVaultBundle(
                deviceToken = "dt1",
                cfAccess = InboxCfAccessCredentials("cid1", "csec1"),
                pushKeys = keys,
            ),
            fake.getInboxCredentials("m1"),
        )

        fake.clearInboxCfAccess("m1")
        assertNull(fake.getInboxCredentials("m1")?.cfAccess)
        assertEquals("dt1", fake.getInboxCredentials("m1")?.deviceToken)

        fake.deleteInboxCredentials("m1")
        assertNull(fake.getInboxCredentials("m1"))
    }
}
