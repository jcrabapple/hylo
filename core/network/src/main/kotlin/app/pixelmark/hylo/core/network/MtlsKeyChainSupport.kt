package app.pixelmark.hylo.core.network

import android.content.Context
import android.security.KeyChain
import android.security.KeyChainException
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * Canonical `(host, port)` key used to scope Android `KeyChain` client certificate presentation
 * strictly to the exact paired gateway host and port (or pending onboarding host).
 */
data class MtlsHostPort(
    val host: String,
    val port: Int,
) {
    companion object {
        fun normalizeHost(rawHost: String): String =
            rawHost.trim().removeSurrounding("[", "]").lowercase()

        fun create(host: String, port: Int): MtlsHostPort? {
            val normalized = normalizeHost(host)
            if (normalized.isEmpty() || port !in 1..65535) return null
            return MtlsHostPort(host = normalized, port = port)
        }

        fun parse(baseUrl: String): MtlsHostPort? {
            val trimmed = baseUrl.trim()
            if (trimmed.isEmpty()) return null
            val httpUrl = trimmed.toHttpUrlOrNull() ?: return null
            return create(host = httpUrl.host, port = httpUrl.port)
        }
    }
}

/**
 * Abstraction over Android [KeyChain.getPrivateKey] and [KeyChain.getCertificateChain] so
 * [HostScopedKeyChainKeyManager] can be unit-tested on the JVM without device KeyChain IPC.
 */
interface KeyChainCredentialProvider {
    @Throws(KeyChainException::class, InterruptedException::class)
    fun getPrivateKey(alias: String): PrivateKey?

    @Throws(KeyChainException::class, InterruptedException::class)
    fun getCertificateChain(alias: String): Array<X509Certificate>?
}

class AndroidKeyChainCredentialProvider(
    context: Context,
) : KeyChainCredentialProvider {
    private val appContext: Context = context.applicationContext

    @Throws(KeyChainException::class, InterruptedException::class)
    override fun getPrivateKey(alias: String): PrivateKey? =
        KeyChain.getPrivateKey(appContext, alias)

    @Throws(KeyChainException::class, InterruptedException::class)
    override fun getCertificateChain(alias: String): Array<X509Certificate>? =
        KeyChain.getCertificateChain(appContext, alias)
}

internal data class ClientCertLookupFailure(
    val host: String,
    val alias: String,
    val timestampMs: Long,
)

/**
 * Records recent client-certificate KeyChain lookup failures (missing or revoked alias) keyed by
 * normalized host so [mapThrowableToNetworkError] can surface actionable [GatewayNetworkError.TlsFailure]
 * guidance instead of a generic TLS error.
 */
internal object ClientCertFailureTracker {
    private const val FAILURE_TTL_MS: Long = 15_000L
    private val recentFailures = ConcurrentHashMap<String, ClientCertLookupFailure>()

    fun recordMissingOrRevoked(
        host: String,
        alias: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val normalized = MtlsHostPort.normalizeHost(host)
        if (normalized.isEmpty()) return
        recentFailures[normalized] = ClientCertLookupFailure(
            host = normalized,
            alias = alias,
            timestampMs = nowMs,
        )
    }

    fun clear(host: String) {
        val normalized = MtlsHostPort.normalizeHost(host)
        if (normalized.isEmpty()) return
        recentFailures.remove(normalized)
    }

    fun consumeRecentFailure(
        host: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ClientCertLookupFailure? {
        val normalized = MtlsHostPort.normalizeHost(host)
        if (normalized.isEmpty()) return null
        val entry = recentFailures.remove(normalized) ?: return null
        return entry.takeIf { nowMs - it.timestampMs <= FAILURE_TTL_MS }
    }

    internal fun clearAllForTest() {
        recentFailures.clear()
    }
}

/**
 * Thread-safe registry mapping exact `(host, port)` pairs to opaque Android `KeyChain` aliases.
 *
 * - Stores ONLY alias strings in memory (never raw private keys or certificates).
 * - Scopes every lookup to the exact `(host, port)` of a paired [MachineEntity] or the active
 *   pending onboarding probe host, so Hylo never presents a client certificate to unrelated
 *   endpoints such as Nous Portal.
 * - Notifies registered listeners (such as OkHttp's `ConnectionPool.evictAll`) whenever aliases
 *   change so subsequent requests perform a fresh TLS handshake.
 */
class ClientCertRegistry(
    private val machineDao: MachineDao? = null,
    scope: CoroutineScope? = null,
) {
    private data class PairedMachineEntry(
        val hostPort: MtlsHostPort,
        val alias: String?,
        val isPrimary: Boolean,
    )

    private data class PendingOverride(
        val hostPort: MtlsHostPort,
        val alias: String?,
    )

    private val pairedByMachineId = ConcurrentHashMap<String, PairedMachineEntry>()
    private val pendingOverride = AtomicReference<PendingOverride?>(null)
    private val initialLoadComplete = AtomicBoolean(machineDao == null)
    private val changeListeners = CopyOnWriteArrayList<() -> Unit>()

    init {
        if (machineDao != null && scope != null) {
            scope.launch(Dispatchers.IO) {
                machineDao.observeMachines().collect { machines ->
                    syncPairedMachines(machines)
                    initialLoadComplete.set(true)
                }
            }
        }
    }

    fun addOnChangeListener(listener: () -> Unit) {
        changeListeners.add(listener)
    }

    fun syncPairedMachines(machines: List<MachineEntity>) {
        val next = HashMap<String, PairedMachineEntry>(machines.size)
        for (machine in machines) {
            val hostPort = MtlsHostPort.parse(machine.baseUrl) ?: continue
            next[machine.machineId] = PairedMachineEntry(
                hostPort = hostPort,
                alias = normalizeAlias(machine.clientCertAlias),
                isPrimary = machine.isPrimary,
            )
        }
        val changed = pairedByMachineId != next
        pairedByMachineId.clear()
        pairedByMachineId.putAll(next)
        if (changed) {
            notifyChanged()
        }
    }

    fun setPairedHostAlias(machineId: String, baseUrl: String, alias: String?) {
        val hostPort = MtlsHostPort.parse(baseUrl) ?: return
        val normalized = normalizeAlias(alias)
        val existing = pairedByMachineId[machineId]
        val entry = PairedMachineEntry(
            hostPort = hostPort,
            alias = normalized,
            isPrimary = existing?.isPrimary ?: true,
        )
        pairedByMachineId[machineId] = entry
        ClientCertFailureTracker.clear(hostPort.host)
        notifyChanged()
    }

    fun removePairedMachine(machineId: String) {
        val removed = pairedByMachineId.remove(machineId)
        if (removed != null) {
            ClientCertFailureTracker.clear(removed.hostPort.host)
            notifyChanged()
        }
    }

    /**
     * Scopes an alias (or explicit `null` when clearing during re-auth) to the pending onboarding
     * host while probing, exchanging PKCE codes, or verifying a session token before persisting.
     */
    fun setPendingOnboardingHost(baseUrl: String, alias: String?) {
        val hostPort = MtlsHostPort.parse(baseUrl)
        if (hostPort == null) {
            clearPendingOnboardingHost()
            return
        }
        val normalized = normalizeAlias(alias)
        val next = PendingOverride(hostPort = hostPort, alias = normalized)
        val prev = pendingOverride.getAndSet(next)
        ClientCertFailureTracker.clear(hostPort.host)
        if (prev != next) {
            notifyChanged()
        }
    }

    fun clearPendingOnboardingHost() {
        val prev = pendingOverride.getAndSet(null)
        if (prev != null) {
            notifyChanged()
        }
    }

    /**
     * Resolves the configured `KeyChain` alias for an exact `(host, port)` pair, or `null` if no
     * client certificate should be presented. Safe to invoke on OkHttp's background TLS thread.
     */
    fun resolveAlias(host: String, port: Int): String? {
        val target = MtlsHostPort.create(host, port) ?: return null
        ensureInitialSnapshotLoaded()

        val pending = pendingOverride.get()
        if (pending != null && pending.hostPort == target) {
            return pending.alias
        }

        var fallbackAlias: String? = null
        for (entry in pairedByMachineId.values) {
            if (entry.hostPort != target) continue
            if (entry.isPrimary) {
                return entry.alias
            }
            if (fallbackAlias == null && entry.alias != null) {
                fallbackAlias = entry.alias
            }
        }
        return fallbackAlias
    }

    private fun ensureInitialSnapshotLoaded() {
        if (initialLoadComplete.get()) return
        val dao = machineDao ?: return
        synchronized(this) {
            if (initialLoadComplete.get()) return
            runCatching {
                val machines = runBlocking(Dispatchers.IO) { dao.listMachines() }
                syncPairedMachines(machines)
            }
            initialLoadComplete.set(true)
        }
    }

    private fun notifyChanged() {
        for (listener in changeListeners) {
            runCatching { listener() }
        }
    }

    private fun normalizeAlias(alias: String?): String? =
        alias?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Host-aware [X509ExtendedKeyManager] backed by Android [KeyChain] (`KeyChain.getPrivateKey` and
 * `KeyChain.getCertificateChain`).
 *
 * - Presents a client certificate ONLY when the TLS peer's exact `(host, port)` matches a
 *   configured entry in [ClientCertRegistry].
 * - Returns `null` for all unrelated hosts (never leaks client certs to Nous Portal or other hosts).
 * - Handles missing/revoked aliases, [KeyChainException], and [InterruptedException] cleanly by
 *   recording the host failure in [ClientCertFailureTracker] and returning `null` so the TLS
 *   handshake fails cleanly without crashing.
 */
class HostScopedKeyChainKeyManager(
    private val registry: ClientCertRegistry,
    private val credentialProvider: KeyChainCredentialProvider,
) : X509ExtendedKeyManager() {

    override fun chooseClientAlias(
        keyType: Array<out String>?,
        issuers: Array<out Principal>?,
        socket: Socket?,
    ): String? {
        val (host, port) = extractPeerHostPort(socket) ?: return null
        return chooseAliasForPeer(host = host, port = port, keyTypes = keyType)
    }

    override fun chooseEngineClientAlias(
        keyType: Array<out String>?,
        issuers: Array<out Principal>?,
        engine: SSLEngine?,
    ): String? {
        val host = engine?.peerHost?.takeIf { it.isNotBlank() } ?: return null
        val port = engine.peerPort
        if (port !in 1..65535) return null
        return chooseAliasForPeer(host = host, port = port, keyTypes = keyType)
    }

    override fun getCertificateChain(alias: String?): Array<X509Certificate>? {
        val safeAlias = alias?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            credentialProvider.getCertificateChain(safeAlias)?.takeIf { it.isNotEmpty() }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(TAG, "Interrupted while loading KeyChain certificate chain")
            null
        } catch (ex: KeyChainException) {
            Log.w(TAG, "KeyChain failed to load certificate chain: ${ex::class.java.simpleName}")
            null
        } catch (ex: SecurityException) {
            Log.w(TAG, "SecurityException loading KeyChain certificate chain: ${ex::class.java.simpleName}")
            null
        } catch (ex: IllegalStateException) {
            Log.w(TAG, "IllegalStateException loading KeyChain certificate chain: ${ex::class.java.simpleName}")
            null
        }
    }

    override fun getPrivateKey(alias: String?): PrivateKey? {
        val safeAlias = alias?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            credentialProvider.getPrivateKey(safeAlias)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(TAG, "Interrupted while loading KeyChain private key")
            null
        } catch (ex: KeyChainException) {
            Log.w(TAG, "KeyChain failed to load private key: ${ex::class.java.simpleName}")
            null
        } catch (ex: SecurityException) {
            Log.w(TAG, "SecurityException loading KeyChain private key: ${ex::class.java.simpleName}")
            null
        } catch (ex: IllegalStateException) {
            Log.w(TAG, "IllegalStateException loading KeyChain private key: ${ex::class.java.simpleName}")
            null
        }
    }

    override fun getClientAliases(
        keyType: String?,
        issuers: Array<out Principal>?,
    ): Array<String>? = null

    override fun getServerAliases(
        keyType: String?,
        issuers: Array<out Principal>?,
    ): Array<String>? = null

    override fun chooseServerAlias(
        keyType: String?,
        issuers: Array<out Principal>?,
        socket: Socket?,
    ): String? = null

    override fun chooseEngineServerAlias(
        keyType: String?,
        issuers: Array<out Principal>?,
        engine: SSLEngine?,
    ): String? = null

    private fun chooseAliasForPeer(
        host: String,
        port: Int,
        keyTypes: Array<out String>?,
    ): String? {
        val alias = registry.resolveAlias(host = host, port = port) ?: return null
        val privateKey = try {
            credentialProvider.getPrivateKey(alias)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        } catch (_: KeyChainException) {
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        } catch (_: SecurityException) {
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        } catch (_: IllegalStateException) {
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        }

        val chain = try {
            credentialProvider.getCertificateChain(alias)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        } catch (_: KeyChainException) {
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        } catch (_: SecurityException) {
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        } catch (_: IllegalStateException) {
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        }

        if (privateKey == null || chain == null || chain.isEmpty()) {
            ClientCertFailureTracker.recordMissingOrRevoked(host = host, alias = alias)
            return null
        }

        if (!isKeyAlgorithmCompatible(privateKey.algorithm, keyTypes)) {
            return null
        }

        ClientCertFailureTracker.clear(host)
        return alias
    }

    private fun isKeyAlgorithmCompatible(
        keyAlgorithm: String?,
        requestedKeyTypes: Array<out String>?,
    ): Boolean {
        if (requestedKeyTypes.isNullOrEmpty() || keyAlgorithm.isNullOrBlank()) return true
        val normalizedAlg = keyAlgorithm.uppercase()
        return requestedKeyTypes.any { rawType ->
            val type = rawType.uppercase()
            type == normalizedAlg ||
                type.startsWith("${normalizedAlg}_") ||
                (normalizedAlg == "EC" && type.contains("EC")) ||
                (normalizedAlg == "RSA" && type.contains("RSA"))
        }
    }

    private fun extractPeerHostPort(socket: Socket?): Pair<String, Int>? {
        if (socket == null) return null
        val remote = socket.remoteSocketAddress as? InetSocketAddress
        val sslSessionHost = (socket as? SSLSocket)?.handshakeSession?.peerHost?.takeIf { it.isNotBlank() }
        // Prefer handshakeSession.peerHost or InetSocketAddress.hostString (never triggers reverse DNS).
        val host = sslSessionHost
            ?: remote?.hostString?.takeIf { it.isNotBlank() }
            ?: socket.inetAddress?.hostAddress?.takeIf { it.isNotBlank() }
            ?: return null
        val port = remote?.port?.takeIf { it in 1..65535 }
            ?: socket.port.takeIf { it in 1..65535 }
            ?: return null
        return host to port
    }

    companion object {
        private const val TAG = "HostScopedKeyManager"
    }
}

internal data class PlatformTlsConfig(
    val sslSocketFactory: SSLSocketFactory,
    val trustManager: X509TrustManager,
)

/**
 * Builds an [SSLContext] using the platform default [X509TrustManager] (which honors Android's
 * `network_security_config.xml` system + user Root CAs and preserves strict certificate chain and
 * hostname verification) paired with [keyManager] for per-host KeyChain mTLS.
 */
internal fun createPlatformTlsConfig(
    keyManager: X509ExtendedKeyManager,
): PlatformTlsConfig {
    val trustManagerFactory = TrustManagerFactory.getInstance(
        TrustManagerFactory.getDefaultAlgorithm(),
    )
    trustManagerFactory.init(null as KeyStore?)
    val trustManager = trustManagerFactory.trustManagers
        .filterIsInstance<X509TrustManager>()
        .firstOrNull()
        ?: error("No platform default X509TrustManager available.")
    val sslContext = SSLContext.getInstance("TLS")
    sslContext.init(arrayOf(keyManager), arrayOf(trustManager), null)
    return PlatformTlsConfig(
        sslSocketFactory = sslContext.socketFactory,
        trustManager = trustManager,
    )
}
