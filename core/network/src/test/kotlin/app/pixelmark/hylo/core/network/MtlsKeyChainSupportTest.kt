package app.pixelmark.hylo.core.network

import android.security.KeyChainException
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.CertPathValidatorException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MtlsKeyChainSupportTest {

    private lateinit var testPrivateKey: PrivateKey
    private lateinit var fakeCertChain: Array<X509Certificate>

    @Before
    fun setUp() {
        ClientCertFailureTracker.clearAllForTest()
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        testPrivateKey = keyPair.private
        val dummyCert = object : X509Certificate() {
            override fun checkValidity() = Unit
            override fun checkValidity(date: java.util.Date?) = Unit
            override fun getVersion(): Int = 3
            override fun getSerialNumber(): java.math.BigInteger = java.math.BigInteger.ONE
            override fun getIssuerDN(): java.security.Principal = javax.security.auth.x500.X500Principal("CN=TestCA")
            override fun getSubjectDN(): java.security.Principal = javax.security.auth.x500.X500Principal("CN=TestClient")
            override fun getNotBefore(): java.util.Date = java.util.Date(0)
            override fun getNotAfter(): java.util.Date = java.util.Date(Long.MAX_VALUE)
            override fun getTBSCertificate(): ByteArray = ByteArray(0)
            override fun getSignature(): ByteArray = ByteArray(0)
            override fun getSigAlgName(): String = "SHA256withRSA"
            override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
            override fun getSigAlgParams(): ByteArray? = null
            override fun getIssuerUniqueID(): BooleanArray? = null
            override fun getSubjectUniqueID(): BooleanArray? = null
            override fun getKeyUsage(): BooleanArray? = null
            override fun getBasicConstraints(): Int = -1
            override fun getEncoded(): ByteArray = ByteArray(0)
            override fun verify(key: java.security.PublicKey?) = Unit
            override fun verify(key: java.security.PublicKey?, sigProvider: String?) = Unit
            override fun toString(): String = "DummyX509Certificate"
            override fun getPublicKey(): java.security.PublicKey = keyPair.public
            override fun hasUnsupportedCriticalExtension(): Boolean = false
            override fun getCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
            override fun getNonCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
            override fun getExtensionValue(oid: String?): ByteArray? = null
        }
        fakeCertChain = arrayOf(dummyCert)
    }

    @After
    fun tearDown() {
        ClientCertFailureTracker.clearAllForTest()
        // Clear interrupt flag if any test triggered InterruptedException handling.
        Thread.interrupted()
    }

    @Test
    fun chooseClientAlias_presentsAliasOnlyForExactPairedHostAndPort() {
        val registry = ClientCertRegistry()
        registry.syncPairedMachines(
            listOf(
                MachineEntity(
                    machineId = "m1",
                    displayName = "Private Gateway",
                    baseUrl = "https://gateway.internal:8443",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "session_token",
                    allowPrivateCleartext = false,
                    clientCertAlias = "corp-mtls-alias",
                    isPrimary = true,
                    createdAtEpochMs = 1L,
                ),
            ),
        )
        val provider = FakeKeyChainCredentialProvider(
            privateKeys = mapOf("corp-mtls-alias" to testPrivateKey),
            certChains = mapOf("corp-mtls-alias" to fakeCertChain),
        )
        val keyManager = HostScopedKeyChainKeyManager(
            registry = registry,
            credentialProvider = provider,
        )

        // Exact matching (host, port) receives the configured alias.
        assertEquals(
            "corp-mtls-alias",
            keyManager.chooseClientAlias(
                arrayOf("RSA"),
                null,
                fakeSocket("gateway.internal", 8443),
            ),
        )
        // Case-insensitive host match on exact port works.
        assertEquals(
            "corp-mtls-alias",
            keyManager.chooseClientAlias(
                arrayOf("RSA"),
                null,
                fakeSocket("GATEWAY.INTERNAL", 8443),
            ),
        )
        // Different port on same host MUST NOT receive the client cert.
        assertNull(
            keyManager.chooseClientAlias(
                arrayOf("RSA"),
                null,
                fakeSocket("gateway.internal", 443),
            ),
        )
        // Unrelated third-party host (e.g., Nous Portal) MUST NOT receive the client cert.
        assertNull(
            keyManager.chooseClientAlias(
                arrayOf("RSA"),
                null,
                fakeSocket("portal.nousresearch.com", 443),
            ),
        )
    }

    @Test
    fun pendingOnboardingHost_overridesPairedAliasAndClearsCleanly() {
        val registry = ClientCertRegistry()
        val changeCount = AtomicInteger(0)
        registry.addOnChangeListener { changeCount.incrementAndGet() }

        registry.setPairedHostAlias(
            machineId = "m1",
            baseUrl = "https://gateway.internal:8443",
            alias = "old-alias",
        )
        assertEquals("old-alias", registry.resolveAlias("gateway.internal", 8443))

        // Pending onboarding override with a new alias takes precedence for that exact host+port.
        registry.setPendingOnboardingHost("https://gateway.internal:8443", "new-alias")
        assertEquals("new-alias", registry.resolveAlias("gateway.internal", 8443))
        assertNull(registry.resolveAlias("portal.nousresearch.com", 443))

        // Explicit null override suppresses the paired alias during re-auth if user cleared it.
        registry.setPendingOnboardingHost("https://gateway.internal:8443", null)
        assertNull(registry.resolveAlias("gateway.internal", 8443))

        // Clearing pending host restores the paired machine's alias.
        registry.clearPendingOnboardingHost()
        assertEquals("old-alias", registry.resolveAlias("gateway.internal", 8443))

        // Removing the paired machine removes its alias.
        registry.removePairedMachine("m1")
        assertNull(registry.resolveAlias("gateway.internal", 8443))
        assertTrue(changeCount.get() >= 4)
    }

    @Test
    fun missingOrRevokedAlias_andKeyChainExceptions_failCleanlyAndRecordTracker() {
        val registry = ClientCertRegistry()
        registry.setPendingOnboardingHost("https://mtls.internal:443", "revoked-alias")

        // 1. Missing alias (KeyChain returns null)
        val missingProvider = FakeKeyChainCredentialProvider()
        val missingKeyManager = HostScopedKeyChainKeyManager(registry, missingProvider)
        assertNull(
            missingKeyManager.chooseClientAlias(
                arrayOf("RSA"),
                null,
                fakeSocket("mtls.internal", 443),
            ),
        )
        val recordedMissing = ClientCertFailureTracker.consumeRecentFailure("mtls.internal")
        assertNotNull(recordedMissing)
        assertEquals("revoked-alias", recordedMissing?.alias)

        // 2. KeyChainException
        val exceptionProvider = FakeKeyChainCredentialProvider(
            privateKeyError = KeyChainException("Access revoked"),
        )
        val exceptionKeyManager = HostScopedKeyChainKeyManager(registry, exceptionProvider)
        assertNull(
            exceptionKeyManager.chooseClientAlias(
                arrayOf("RSA"),
                null,
                fakeSocket("mtls.internal", 443),
            ),
        )
        assertNull(exceptionKeyManager.getPrivateKey("revoked-alias"))
        val recordedKeyChainError = ClientCertFailureTracker.consumeRecentFailure("mtls.internal")
        assertNotNull(recordedKeyChainError)
        assertEquals("revoked-alias", recordedKeyChainError?.alias)

        // 3. InterruptedException
        val interruptedProvider = FakeKeyChainCredentialProvider(
            certChainError = InterruptedException("interrupted"),
            privateKeys = mapOf("revoked-alias" to testPrivateKey),
        )
        val interruptedKeyManager = HostScopedKeyChainKeyManager(registry, interruptedProvider)
        assertNull(
            interruptedKeyManager.chooseClientAlias(
                arrayOf("RSA"),
                null,
                fakeSocket("mtls.internal", 443),
            ),
        )
        assertTrue("Interrupted flag should be restored", Thread.interrupted())
        assertNotNull(ClientCertFailureTracker.consumeRecentFailure("mtls.internal"))
    }

    @Test
    fun mapThrowableToNetworkError_distinguishesTlsFailureReasons() {
        // Missing/revoked client cert recorded by HostScopedKeyChainKeyManager
        ClientCertFailureTracker.recordMissingOrRevoked(host = "mtls.internal", alias = "expired-cert")
        val missingCertError = mapThrowableToNetworkError(
            throwable = SSLHandshakeException("Handshake failed"),
            host = "mtls.internal",
        )
        assertTrue(missingCertError is GatewayNetworkError.TlsFailure)
        val missingTls = missingCertError as GatewayNetworkError.TlsFailure
        assertEquals(TlsFailureReason.CLIENT_CERT_MISSING_OR_REVOKED, missingTls.reason)
        assertTrue(missingTls.message.contains("mtls.internal"))
        assertTrue(missingTls.message.contains("missing or revoked", ignoreCase = true))

        // Untrusted server CA (CertPathValidatorException)
        val untrustedCaError = mapThrowableToNetworkError(
            throwable = SSLHandshakeException("java.security.cert.CertPathValidatorException: Trust anchor for certification path not found.")
                .initCause(CertPathValidatorException("Trust anchor for certification path not found.")),
            host = "ca.internal",
        )
        assertTrue(untrustedCaError is GatewayNetworkError.TlsFailure)
        assertEquals(
            TlsFailureReason.UNTRUSTED_SERVER_CA,
            (untrustedCaError as GatewayNetworkError.TlsFailure).reason,
        )

        // Hostname mismatch
        val hostnameError = mapThrowableToNetworkError(
            throwable = SSLPeerUnverifiedException("Hostname ca.internal not verified"),
            host = "ca.internal",
        )
        assertTrue(hostnameError is GatewayNetworkError.TlsFailure)
        assertEquals(
            TlsFailureReason.HOSTNAME_MISMATCH,
            (hostnameError as GatewayNetworkError.TlsFailure).reason,
        )

        // Server rejected or required client certificate
        val badCertError = mapThrowableToNetworkError(
            throwable = SSLHandshakeException("javax.net.ssl.SSLProtocolException: Read error: SSL_ERROR_SSL: bad_certificate"),
            host = "mtls.internal",
        )
        assertTrue(badCertError is GatewayNetworkError.TlsFailure)
        assertEquals(
            TlsFailureReason.CLIENT_CERT_REQUIRED_OR_REJECTED,
            (badCertError as GatewayNetworkError.TlsFailure).reason,
        )
    }

    @Test
    fun createPlatformTlsConfig_usesPlatformDefaultTrustManager() {
        val registry = ClientCertRegistry()
        val keyManager = HostScopedKeyChainKeyManager(registry, FakeKeyChainCredentialProvider())
        val tlsConfig = createPlatformTlsConfig(keyManager)
        assertNotNull(tlsConfig.sslSocketFactory)
        assertNotNull(tlsConfig.trustManager)
        assertTrue(tlsConfig.trustManager.acceptedIssuers != null)
    }

    private fun fakeSocket(host: String, port: Int): Socket = object : Socket() {
        private val addr = InetSocketAddress.createUnresolved(host, port)
        override fun getRemoteSocketAddress(): SocketAddress = addr
        override fun getPort(): Int = port
    }

    private class FakeKeyChainCredentialProvider(
        private val privateKeys: Map<String, PrivateKey> = emptyMap(),
        private val certChains: Map<String, Array<X509Certificate>> = emptyMap(),
        private val privateKeyError: Throwable? = null,
        private val certChainError: Throwable? = null,
    ) : KeyChainCredentialProvider {
        override fun getPrivateKey(alias: String): PrivateKey? {
            privateKeyError?.let { throw it }
            return privateKeys[alias]
        }

        override fun getCertificateChain(alias: String): Array<X509Certificate>? {
            certChainError?.let { throw it }
            return certChains[alias]
        }
    }
}
