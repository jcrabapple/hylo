package app.pixelmark.hylo.core.security

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class EndpointSecurityValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val literalOnlyValidator = EndpointSecurityValidator(
        dnsResolver = { host ->
            val clean = host.removeSurrounding("[", "]")
            listOf(InetAddress.getByName(clean))
        },
    )

    @Test
    fun httpsUrls_normalizeTrailingSlashesAndAlwaysAllowWithoutCleartextOptIn() {
        val result = literalOnlyValidator.validate(
            rawUrl = "  https://Hermes.Snakepit.US///  ",
            allowPrivateCleartext = false,
        )
        assertTrue("Expected Valid, got $result", result is EndpointValidationResult.Valid)
        val valid = result as EndpointValidationResult.Valid
        assertEquals("https://hermes.snakepit.us", valid.normalizedBaseUrl)
        assertEquals("https", valid.scheme)
        assertEquals("hermes.snakepit.us", valid.host)
        assertFalse(valid.isCleartext)
        assertEquals("wss://hermes.snakepit.us/api/ws", valid.toWebSocketUrl())
    }

    @Test
    fun urlNormalization_rejectsUserinfoQueryFragmentAndUnsupportedSchemes() {
        val userInfo = literalOnlyValidator.validate(
            rawUrl = "https://user:pass@hermes.snakepit.us",
            allowPrivateCleartext = true,
        )
        assertTrue(userInfo is EndpointValidationResult.Invalid)
        assertEquals(
            EndpointRejectionReason.USERINFO_FORBIDDEN,
            (userInfo as EndpointValidationResult.Invalid).reason,
        )

        val query = literalOnlyValidator.validate(
            rawUrl = "https://hermes.snakepit.us?token=secret",
            allowPrivateCleartext = false,
        )
        assertEquals(
            EndpointRejectionReason.QUERY_OR_FRAGMENT_FORBIDDEN,
            (query as EndpointValidationResult.Invalid).reason,
        )

        val fragment = literalOnlyValidator.validate(
            rawUrl = "https://hermes.snakepit.us#section",
            allowPrivateCleartext = false,
        )
        assertEquals(
            EndpointRejectionReason.QUERY_OR_FRAGMENT_FORBIDDEN,
            (fragment as EndpointValidationResult.Invalid).reason,
        )

        val badScheme = literalOnlyValidator.validate(
            rawUrl = "ftp://192.168.1.10:9120",
            allowPrivateCleartext = true,
        )
        assertEquals(
            EndpointRejectionReason.UNSUPPORTED_SCHEME,
            (badScheme as EndpointValidationResult.Invalid).reason,
        )

        val jsScheme = literalOnlyValidator.validate(
            rawUrl = "javascript:alert(1)",
            allowPrivateCleartext = true,
        )
        assertEquals(
            EndpointRejectionReason.UNSUPPORTED_SCHEME,
            (jsScheme as EndpointValidationResult.Invalid).reason,
        )

        val lanHostPort = literalOnlyValidator.validate(
            rawUrl = "192.168.1.50:9120",
            allowPrivateCleartext = false,
        )
        assertEquals(
            EndpointRejectionReason.INVALID_SYNTAX,
            (lanHostPort as EndpointValidationResult.Invalid).reason,
        )
        assertTrue(lanHostPort.message.contains("http://"))

        val tsHostPort = literalOnlyValidator.validate(
            rawUrl = "100.64.1.5:9120",
            allowPrivateCleartext = false,
        )
        assertEquals(
            EndpointRejectionReason.INVALID_SYNTAX,
            (tsHostPort as EndpointValidationResult.Invalid).reason,
        )
        assertTrue(tsHostPort.message.contains("100.64.1.5:9120"))

        val blank = literalOnlyValidator.validate(
            rawUrl = "   ",
            allowPrivateCleartext = false,
        )
        assertEquals(
            EndpointRejectionReason.BLANK_URL,
            (blank as EndpointValidationResult.Invalid).reason,
        )

        val outOfRangePort = literalOnlyValidator.validate(
            rawUrl = "https://hermes.snakepit.us:99999",
            allowPrivateCleartext = false,
        )
        assertEquals(
            EndpointRejectionReason.INVALID_SYNTAX,
            (outOfRangePort as EndpointValidationResult.Invalid).reason,
        )
    }

    @Test
    fun cleartextHttp_rejectedWhenPrivateOptInIsFalse() {
        val lan = literalOnlyValidator.validate(
            rawUrl = "http://192.168.1.67:9121",
            allowPrivateCleartext = false,
        )
        assertTrue(lan is EndpointValidationResult.Invalid)
        assertEquals(
            EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
            (lan as EndpointValidationResult.Invalid).reason,
        )

        val tailscale = literalOnlyValidator.validate(
            rawUrl = "http://100.101.102.103:9120",
            allowPrivateCleartext = false,
        )
        assertEquals(
            EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
            (tailscale as EndpointValidationResult.Invalid).reason,
        )
    }

    @Test
    fun tailscaleCgnat_enforcesExact100_64_Slash10Boundaries() {
        val insideMid = literalOnlyValidator.validate(
            rawUrl = "http://100.101.102.103:9120/",
            allowPrivateCleartext = true,
        )
        assertTrue("Expected Tailscale IP to pass: $insideMid", insideMid is EndpointValidationResult.Valid)
        assertEquals(
            "http://100.101.102.103:9120",
            (insideMid as EndpointValidationResult.Valid).normalizedBaseUrl,
        )
        assertEquals("ws://100.101.102.103:9120/api/ws", insideMid.toWebSocketUrl())

        val insideLowerEdge = literalOnlyValidator.validate(
            rawUrl = "http://100.64.0.0:9120",
            allowPrivateCleartext = true,
        )
        assertTrue(insideLowerEdge is EndpointValidationResult.Valid)

        val insideUpperEdge = literalOnlyValidator.validate(
            rawUrl = "http://100.127.255.255:9120",
            allowPrivateCleartext = true,
        )
        assertTrue(insideUpperEdge is EndpointValidationResult.Valid)

        val outsideLowerEdge = literalOnlyValidator.validate(
            rawUrl = "http://100.63.255.255:9120",
            allowPrivateCleartext = true,
        )
        assertEquals(
            EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
            (outsideLowerEdge as EndpointValidationResult.Invalid).reason,
        )

        val outsideUpperEdge = literalOnlyValidator.validate(
            rawUrl = "http://100.128.0.1:9120",
            allowPrivateCleartext = true,
        )
        assertEquals(
            EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
            (outsideUpperEdge as EndpointValidationResult.Invalid).reason,
        )
    }

    @Test
    fun loopbackRfc1918AndIpv6Ula_enforcedAgainstPublicAddresses() {
        val allowedUrls = listOf(
            "http://127.0.0.1:9120",
            "http://[::1]:9120",
            "http://10.0.0.42:9120",
            "http://172.16.0.1:9120",
            "http://172.31.255.254:9120",
            "http://192.168.1.67:9121",
            "http://[fc00::1]:9120",
            "http://[fd12:3456:789a::1]:9120",
        )
        for (url in allowedUrls) {
            val res = literalOnlyValidator.validate(url, allowPrivateCleartext = true)
            assertTrue("Expected $url to be valid, got $res", res is EndpointValidationResult.Valid)
        }

        val forbiddenPublicUrls = listOf(
            "http://8.8.8.8:9120",
            "http://11.0.0.1:9120",
            "http://172.15.255.255:9120",
            "http://172.32.0.0:9120",
            "http://192.169.1.1:9120",
            "http://[fbff::1]:9120",
            "http://[fe80::1]:9120",
            "http://[2606:4700:4700::1111]:9120",
        )
        for (url in forbiddenPublicUrls) {
            val res = literalOnlyValidator.validate(url, allowPrivateCleartext = true)
            assertTrue("Expected $url to fail closed, got $res", res is EndpointValidationResult.Invalid)
            assertEquals(
                "Wrong reason for $url",
                EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                (res as EndpointValidationResult.Invalid).reason,
            )
        }
    }

    @Test
    fun multiRecordDns_failsClosedIfAnyResolvedAddressIsPublicOrUnresolvable() {
        val mixedValidator = EndpointSecurityValidator(
            dnsResolver = { host ->
                when (host) {
                    "dual-private.lan" -> listOf(
                        InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 10)),
                        InetAddress.getByAddress(byteArrayOf(100, 88, 1, 2)),
                    )
                    "dns-rebind.lan" -> listOf(
                        InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 10)),
                        InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34)),
                    )
                    else -> throw UnknownHostException("No such host: $host")
                }
            },
        )

        val allPrivate = mixedValidator.validate("http://dual-private.lan:9120", allowPrivateCleartext = true)
        assertTrue(allPrivate is EndpointValidationResult.Valid)

        val mixedPublic = mixedValidator.validate("http://dns-rebind.lan:9120", allowPrivateCleartext = true)
        assertEquals(
            EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
            (mixedPublic as EndpointValidationResult.Invalid).reason,
        )

        val unresolvable = mixedValidator.validate("http://missing.lan:9120", allowPrivateCleartext = true)
        assertEquals(
            EndpointRejectionReason.DNS_RESOLUTION_FAILED,
            (unresolvable as EndpointValidationResult.Invalid).reason,
        )
    }

    @Test
    fun credentialVaults_roundTripSecretsRedactToStringAndDetectCiphertextTampering() = runTest {
        val rawAccess = "at_live_super_secret_token_123"
        val rawRefresh = "rt_live_super_secret_token_456"
        val rawSession = "st_deployment_secret_789"
        val rawCfSecret = "cf_access_secret_xyz"

        val creds = MachineCredentials(
            accessToken = rawAccess,
            refreshToken = rawRefresh,
            sessionToken = rawSession,
            expiresAtEpochSeconds = 1797270000L,
            provider = "nous",
            userId = "u-1",
            customHeaders = mapOf("CF-Access-Client-Secret" to rawCfSecret),
        )
        val rendered = creds.toString()
        assertTrue(rendered.contains("[REDACTED]"))
        assertFalse(rendered.contains(rawAccess))
        assertFalse(rendered.contains(rawRefresh))
        assertFalse(rendered.contains(rawSession))
        assertFalse(rendered.contains(rawCfSecret))

        // 1. InMemoryCredentialVault lifecycle
        val memoryVault = InMemoryCredentialVault()
        memoryVault.saveCustomHeaders("m-1", mapOf("CF-Access-Client-Secret" to rawCfSecret))
        memoryVault.saveNativeTokens(
            machineId = "m-1",
            accessToken = rawAccess,
            refreshToken = rawRefresh,
            expiresAtEpochSeconds = 1797270000L,
            provider = "nous",
            userId = "u-1",
        )
        val memLoaded = memoryVault.getCredentials("m-1")
        assertNotNull(memLoaded)
        assertEquals(rawAccess, memLoaded?.bearerToken)
        assertEquals(rawRefresh, memLoaded?.refreshToken)
        assertEquals(rawCfSecret, memLoaded?.customHeaders?.get("CF-Access-Client-Secret"))

        memoryVault.clearAuthTokens("m-1")
        val afterClear = memoryVault.getCredentials("m-1")
        assertNull(afterClear?.bearerToken)
        assertNull(afterClear?.refreshToken)
        assertEquals(rawCfSecret, afterClear?.customHeaders?.get("CF-Access-Client-Secret"))

        memoryVault.deleteCredentials("m-1")
        assertNull(memoryVault.getCredentials("m-1"))

        // 2. KeystoreCredentialVault AES-256-GCM persistence + tamper detection
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val secretKey = keyGen.generateKey()
        val vaultFile = File(tempFolder.newFolder("no_backup"), "hylo_credentials_v1.enc")

        val vaultWriter = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { secretKey },
        )
        vaultWriter.saveCredentials("machine-alpha", creds)
        vaultWriter.saveSessionToken("machine-beta", rawSession)

        assertTrue("Encrypted vault file must exist", vaultFile.exists())
        val rawDiskText = vaultFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse("Disk file leaked accessToken in plaintext", rawDiskText.contains(rawAccess))
        assertFalse("Disk file leaked refreshToken in plaintext", rawDiskText.contains(rawRefresh))
        assertFalse("Disk file leaked sessionToken in plaintext", rawDiskText.contains(rawSession))
        assertFalse("Disk file leaked custom header secret", rawDiskText.contains(rawCfSecret))

        val vaultReader = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { secretKey },
        )
        val alphaReloaded = vaultReader.getCredentials("machine-alpha")
        assertEquals(rawAccess, alphaReloaded?.accessToken)
        assertEquals(rawRefresh, alphaReloaded?.refreshToken)
        assertEquals(rawCfSecret, alphaReloaded?.customHeaders?.get("CF-Access-Client-Secret"))
        assertEquals(rawSession, vaultReader.getCredentials("machine-beta")?.bearerToken)

        // Flip last byte (inside AES-GCM auth tag) -> must reject tampered data, wipe corrupt vault, and return null
        val tampered = vaultFile.readBytes()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0xFF).toByte()
        vaultFile.writeBytes(tampered)

        val tamperedReader = KeystoreCredentialVault(
            storageFile = vaultFile,
            secretKeyProvider = { secretKey },
        )
        assertNull(tamperedReader.getCredentials("machine-alpha"))
        assertFalse("Corrupted vault file should be removed during recovery", vaultFile.exists())
    }
}
