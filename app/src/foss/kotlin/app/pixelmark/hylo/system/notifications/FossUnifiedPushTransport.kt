package app.pixelmark.hylo.system.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.entity.InboxSeenDeliveryEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.InboxPushPayloadDto
import app.pixelmark.hylo.core.network.inbox.InboxPushRegistrationRequest
import app.pixelmark.hylo.core.network.inbox.InboxServerConfig
import app.pixelmark.hylo.core.network.inbox.WebPushCrypto
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.InboxPushKeyMaterial
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Zero-dependency FOSS UnifiedPush transport (ntfy / Sunup / NextPush).
 *
 * Security invariants:
 * - Random 128-bit per-install instance token verified in constant time.
 * - API 34+ `sentFromPackage` verified against configured distributor package.
 * - Strict HTTPS endpoint validation rejecting non-HTTPS, userinfo, fragments, and >1000-char URLs.
 * - Device-first irreversible revoke ([unregisterDistributor]) clears local auth state immediately.
 */
@Singleton
class FossUnifiedPushTransport @Inject constructor() : InboxPushTransport {

    override val isSupported: Boolean = true

    override fun findInstalledDistributors(context: Context): List<String> = runCatching {
        val intent = Intent(ACTION_REGISTER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryBroadcastReceivers(
                intent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryBroadcastReceivers(intent, 0)
        }
        resolved
            .mapNotNull { info ->
                info.activityInfo?.packageName?.trim()?.takeIf { pkg ->
                    pkg.isNotEmpty() && pkg != context.packageName
                }
            }
            .distinct()
    }.getOrDefault(emptyList())

    override fun readConfiguredDistributor(context: Context): String? =
        Companion.readConfiguredDistributor(context)

    override fun registerDistributor(
        context: Context,
        machineId: String,
        distributorPackage: String?,
    ): Boolean {
        val cleanMachineId = machineId.trim()
        if (cleanMachineId.isEmpty()) return false
        val target = distributorPackage?.trim()?.takeIf { it.isNotEmpty() }
            ?: readConfiguredDistributor(context)
            ?: findInstalledDistributors(context).firstOrNull()
            ?: return false
        val token = getOrCreateInstanceToken(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_DISTRIBUTOR, target)
            putString(KEY_MACHINE_ID, cleanMachineId)
        }
        val intent = Intent(ACTION_REGISTER).apply {
            setPackage(target)
            putExtra(EXTRA_APPLICATION, context.packageName)
            putExtra(EXTRA_TOKEN, token)
        }
        return runCatching {
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
    }

    override fun unregisterDistributor(
        context: Context,
        distributorPackage: String?,
    ) {
        val token = readStoredToken(context)
        val target = distributorPackage?.trim()?.takeIf { it.isNotEmpty() }
            ?: readConfiguredDistributor(context)
        clearAuthState(context)
        if (token.isNullOrBlank() || target.isNullOrBlank()) return
        val intent = Intent(ACTION_UNREGISTER).apply {
            setPackage(target)
            putExtra(EXTRA_TOKEN, token)
        }
        runCatching { context.sendBroadcast(intent) }
    }

    companion object {
        const val ACTION_REGISTER: String = "org.unifiedpush.android.distributor.REGISTER"
        const val ACTION_UNREGISTER: String = "org.unifiedpush.android.distributor.UNREGISTER"
        const val ACTION_NEW_ENDPOINT: String = "org.unifiedpush.android.connector.NEW_ENDPOINT"
        const val ACTION_MESSAGE: String = "org.unifiedpush.android.connector.MESSAGE"
        const val ACTION_UNREGISTERED: String = "org.unifiedpush.android.connector.UNREGISTERED"
        const val ACTION_REGISTRATION_FAILED: String = "org.unifiedpush.android.connector.REGISTRATION_FAILED"

        const val EXTRA_APPLICATION: String = "application"
        const val EXTRA_TOKEN: String = "token"
        const val EXTRA_ENDPOINT: String = "endpoint"
        const val EXTRA_BYTES_MESSAGE: String = "bytesMessage"
        const val EXTRA_MESSAGE: String = "message"

        private const val PREFS_NAME: String = "hylo_inbox_unifiedpush_auth"
        private const val KEY_TOKEN: String = "instance_token"
        private const val KEY_DISTRIBUTOR: String = "distributor_package"
        private const val KEY_MACHINE_ID: String = "machine_id"
        private const val TOKEN_BYTE_LENGTH: Int = 16
        internal const val RECEIVER_TIMEOUT_MS: Long = 8_000L

        fun readStoredToken(context: Context): String? =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_TOKEN, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun readConfiguredDistributor(context: Context): String? =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_DISTRIBUTOR, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun readConfiguredMachineId(context: Context): String? =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MACHINE_ID, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        internal fun getOrCreateInstanceToken(context: Context): String {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_TOKEN, null)?.trim()?.takeIf { it.isNotEmpty() }
            if (existing != null) return existing
            val raw = ByteArray(TOKEN_BYTE_LENGTH).also { SecureRandom().nextBytes(it) }
            val hex = raw.joinToString(separator = "") { byte -> "%02x".format(byte) }
            prefs.edit { putString(KEY_TOKEN, hex) }
            return hex
        }

        internal fun clearAuthState(context: Context) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                remove(KEY_TOKEN)
                remove(KEY_DISTRIBUTOR)
                remove(KEY_MACHINE_ID)
            }
        }

        fun isAuthorizedBroadcast(
            expectedToken: String?,
            expectedDistributor: String?,
            receivedToken: String?,
            senderPackage: String?,
        ): Boolean = InboxUnifiedPushValidator.isAuthorizedBroadcast(
            expectedToken = expectedToken,
            expectedDistributor = expectedDistributor,
            receivedToken = receivedToken,
            senderPackage = senderPackage,
        )

        fun isValidHttpsEndpoint(endpoint: String): Boolean =
            InboxUnifiedPushValidator.isValidHttpsEndpoint(endpoint)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class FossInboxPushTransportModule {

    @Binds
    @Singleton
    abstract fun bindInboxPushTransport(
        impl: FossUnifiedPushTransport,
    ): InboxPushTransport
}

/**
 * Exported FOSS-only UnifiedPush connector [BroadcastReceiver].
 *
 * Strictly validates the 128-bit per-install instance token in constant time and API 34+
 * `sentFromPackage` before touching Room, Keystore, or network.
 */
@AndroidEntryPoint
class FossUnifiedPushReceiver : BroadcastReceiver() {

    @Inject
    lateinit var hermesInboxDao: HermesInboxDao

    @Inject
    lateinit var credentialVault: CredentialVault

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    internal var apiClient: HermesInboxApiClient = HermesInboxApiClient()

    internal var clockMs: () -> Long = { System.currentTimeMillis() }

    override fun onReceive(context: Context, intent: Intent) {
        val expectedToken = FossUnifiedPushTransport.readStoredToken(context)
        val expectedDistributor = FossUnifiedPushTransport.readConfiguredDistributor(context)
        val receivedToken = intent.getStringExtra(FossUnifiedPushTransport.EXTRA_TOKEN)
        val senderPackage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            sentFromPackage
        } else {
            null
        }
        if (!FossUnifiedPushTransport.isAuthorizedBroadcast(
                expectedToken = expectedToken,
                expectedDistributor = expectedDistributor,
                receivedToken = receivedToken,
                senderPackage = senderPackage,
            )
        ) {
            return
        }

        val pendingResult = goAsync()
        engineScope.launch {
            try {
                withTimeoutOrNull(FossUnifiedPushTransport.RECEIVER_TIMEOUT_MS) {
                    handleAuthorizedIntent(context, intent)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleAuthorizedIntent(
        context: Context,
        intent: Intent,
    ): Boolean = when (intent.action) {
        FossUnifiedPushTransport.ACTION_NEW_ENDPOINT -> handleNewEndpoint(context, intent)
        FossUnifiedPushTransport.ACTION_MESSAGE -> handleMessage(context, intent)
        FossUnifiedPushTransport.ACTION_UNREGISTERED -> handleUnregistered(context, clearAuth = true)
        FossUnifiedPushTransport.ACTION_REGISTRATION_FAILED -> handleUnregistered(context, clearAuth = false)
        else -> false
    }

    private suspend fun resolveTargetServer(context: Context): InboxServerEntity? {
        val configuredMachineId = FossUnifiedPushTransport.readConfiguredMachineId(context)
        if (!configuredMachineId.isNullOrBlank()) {
            hermesInboxDao.getServer(configuredMachineId)?.let { return it }
        }
        return hermesInboxDao.listServers().firstOrNull()
    }

    private suspend fun handleNewEndpoint(
        context: Context,
        intent: Intent,
    ): Boolean {
        val endpoint = intent.getStringExtra(FossUnifiedPushTransport.EXTRA_ENDPOINT)?.trim().orEmpty()
        if (!FossUnifiedPushTransport.isValidHttpsEndpoint(endpoint)) return false

        val server = resolveTargetServer(context) ?: return false
        if (server.serverUrl.isBlank() || server.deviceId.isBlank()) return false

        val bundle = credentialVault.getInboxCredentials(server.machineId)
        val keyMaterial = bundle?.pushKeys ?: run {
            val generated = WebPushCrypto.generateKeyMaterial()
            val stored = InboxPushKeyMaterial(
                privateKeyPkcs8Base64 = WebPushCrypto.encodeBase64Url(generated.privateKeyPkcs8),
                publicKeyRawBase64 = generated.p256dhBase64Url,
                authSecretBase64 = generated.authBase64Url,
            )
            credentialVault.saveInboxPushKeys(server.machineId, stored)
            stored
        }

        val publicKeyBytes = runCatching { decodeBase64Flexible(keyMaterial.publicKeyRawBase64) }
            .getOrNull() ?: return false
        val authSecretBytes = runCatching { decodeBase64Flexible(keyMaterial.authSecretBase64) }
            .getOrNull() ?: return false

        val serverConfig = InboxServerConfig(
            baseUrl = server.serverUrl,
            bearerToken = bundle?.deviceToken,
            cfAccessClientId = bundle?.cfAccess?.clientId,
            cfAccessClientSecret = bundle?.cfAccess?.clientSecret,
            allowInsecureLanHttp = server.allowInsecureLanHttp,
        )

        return try {
            apiClient.registerPush(
                deviceId = server.deviceId,
                push = InboxPushRegistrationRequest(
                    transport = "unifiedpush",
                    endpoint = endpoint,
                    p256dh = WebPushCrypto.encodeBase64Url(publicKeyBytes),
                    auth = WebPushCrypto.encodeBase64Url(authSecretBytes),
                ),
                serverConfig = serverConfig,
            )
            val distributor = FossUnifiedPushTransport.readConfiguredDistributor(context)
                ?: server.pushDistributor
            hermesInboxDao.upsertServer(
                server.copy(
                    pushEnabled = true,
                    pushDistributor = distributor,
                ),
            )
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun handleMessage(
        context: Context,
        intent: Intent,
    ): Boolean {
        val raw = intent.getByteArrayExtra(FossUnifiedPushTransport.EXTRA_BYTES_MESSAGE)
            ?: intent.getStringExtra(FossUnifiedPushTransport.EXTRA_MESSAGE)
                ?.toByteArray(Charsets.ISO_8859_1)
            ?: return false
        if (raw.isEmpty()) return false

        val server = resolveTargetServer(context) ?: return false
        val pushKeys = credentialVault.getInboxCredentials(server.machineId)?.pushKeys ?: return false

        val privateKeyPkcs8 = runCatching { decodeBase64Flexible(pushKeys.privateKeyPkcs8Base64) }
            .getOrNull() ?: return false
        val publicKeyUncompressed = runCatching { decodeBase64Flexible(pushKeys.publicKeyRawBase64) }
            .getOrNull() ?: return false
        val authSecret = runCatching { decodeBase64Flexible(pushKeys.authSecretBase64) }
            .getOrNull() ?: return false

        val nowMs = clockMs()

        // Tier B: 49-byte stdlib HMAC-SHA256 wake-tickle frame -> verify + trigger delta sync.
        if (WebPushCrypto.isTickleFrame(raw)) {
            val deliveryId = WebPushCrypto.verifyTickleHmac(raw, authSecret) ?: return false
            val insertedRowId = try {
                hermesInboxDao.markDeliverySeenIfNew(
                    InboxSeenDeliveryEntity(
                        machineId = server.machineId,
                        dedupKey = "tickle-$deliveryId",
                        seenAtEpochMs = nowMs,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                return false
            }
            if (insertedRowId > 0L) {
                InboxSyncTrigger.enqueueDeltaSync(context, server.machineId)
            }
            return insertedRowId > 0L
        }

        // Tier A: Self-contained RFC 8291 aes128gcm E2EE display payload.
        val plaintext = runCatching {
            WebPushCrypto.decryptAes128Gcm(
                body = raw,
                privateKeyPkcs8 = privateKeyPkcs8,
                publicKeyUncompressed = publicKeyUncompressed,
                authSecret = authSecret,
            )
        }.getOrNull() ?: return false

        val payload = runCatching {
            HermesInboxJson.decodeFromString(
                InboxPushPayloadDto.serializer(),
                String(plaintext, Charsets.UTF_8),
            )
        }.getOrNull() ?: return false

        val posted = InboxNotificationPoster.post(
            context = context,
            hermesInboxDao = hermesInboxDao,
            machineId = server.machineId,
            payload = payload,
            nowMs = nowMs,
        )
        if (posted) {
            InboxSyncTrigger.enqueueDeltaSync(context, server.machineId)
        }
        return posted
    }

    private suspend fun handleUnregistered(
        context: Context,
        clearAuth: Boolean,
    ): Boolean {
        val server = resolveTargetServer(context)
        if (clearAuth) {
            FossUnifiedPushTransport.clearAuthState(context)
        }
        if (server == null) return false
        return try {
            hermesInboxDao.upsertServer(server.copy(pushEnabled = false))
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    private fun decodeBase64Flexible(raw: String): ByteArray {
        val trimmed = raw.trim()
        return if ('-' in trimmed || '_' in trimmed || !trimmed.endsWith('=')) {
            runCatching { WebPushCrypto.decodeBase64Url(trimmed) }
                .getOrElse { Base64.getDecoder().decode(trimmed) }
        } else {
            Base64.getDecoder().decode(trimmed)
        }
    }
}
